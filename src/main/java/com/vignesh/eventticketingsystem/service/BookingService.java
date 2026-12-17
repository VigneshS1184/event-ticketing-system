package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.dto.BookingCreateRequest;
import com.vignesh.eventticketingsystem.dto.BookingDetailsResponse;
import com.vignesh.eventticketingsystem.dto.BookingResponse;
import com.vignesh.eventticketingsystem.dto.BookingUpdateRequest;
import com.vignesh.eventticketingsystem.dto.RefundRequest;
import com.vignesh.eventticketingsystem.dto.RazorpayRefundResult;

import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.entity.User;
import com.vignesh.eventticketingsystem.entity.RefundStatus;

import com.vignesh.eventticketingsystem.exception.BookingException;
import com.vignesh.eventticketingsystem.exception.BookingNotFoundException;
import com.vignesh.eventticketingsystem.exception.EventNotFoundException;
import com.vignesh.eventticketingsystem.exception.RazorpayRefundOutcomeUnknownException;
import com.vignesh.eventticketingsystem.exception.RazorpayRefundRejectedException;

import com.vignesh.eventticketingsystem.repository.BookingRepository;
import com.vignesh.eventticketingsystem.repository.EventRepository;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import com.vignesh.eventticketingsystem.dto.PaymentOrderResponse;
import com.vignesh.eventticketingsystem.dto.PaymentVerificationRequest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
@Service
public class BookingService {

    @PersistenceContext
    private EntityManager entityManager;

    private final BookingRepository bookingRepository;
    private final EventRepository eventRepository;
    private final UserService userService;
    private final PaymentService paymentService;
    private final BookingExpirationService bookingExpirationService;
    private final BookingCancellationPreparationService cancellationPreparationService;
    private final RefundPaymentLoader refundPaymentLoader;
    private final RazorpayRefundClient razorpayRefundClient;
    private final RefundFinalizationService refundFinalizationService;
    // Handles actual seat reservation/hold operations
    private final SeatService seatService;


    // Constructor injection for all required services and repositories
    public BookingService(
        BookingRepository bookingRepository,
        EventRepository eventRepository,
        UserService userService,
        PaymentService paymentService,
        BookingExpirationService bookingExpirationService,
        BookingCancellationPreparationService cancellationPreparationService,
        RefundPaymentLoader refundPaymentLoader,
        RazorpayRefundClient razorpayRefundClient,
        RefundFinalizationService refundFinalizationService,
        SeatService seatService) {

    this.bookingRepository = bookingRepository;
    this.eventRepository = eventRepository;
    this.userService = userService;
    this.paymentService = paymentService;
    this.bookingExpirationService = bookingExpirationService;
    this.cancellationPreparationService = cancellationPreparationService;
    this.refundPaymentLoader = refundPaymentLoader;
    this.razorpayRefundClient = razorpayRefundClient;
    this.refundFinalizationService = refundFinalizationService;
    this.seatService = seatService;
}


    // Create a new booking
@Transactional
public BookingResponse createBooking(BookingCreateRequest request) {

    // Lock the event row so two users cannot modify ticket inventory simultaneously
    Event event = eventRepository.findByIdWithLock(request.getEventId())
            .orElseThrow(() ->
                    new EventNotFoundException(
                            "Event not found with id: " + request.getEventId()));

    // Quantity must exactly match the number of selected seats
    if (request.getQuantity() != request.getSelectedSeats().size()) {
        throw new BookingException(
                "Number of tickets must match selected seats");
    }

    // Prevent the same seat from being selected multiple times
    if (request.getSelectedSeats().size() !=
            new HashSet<>(request.getSelectedSeats()).size()) {

        throw new BookingException(
                "Duplicate seats are not allowed");
    }

    // Validate that every seat follows our allowed seat format
    validateSeats(request.getSelectedSeats());

    // Make sure enough tickets are available
    if (event.getAvailableTickets() < request.getQuantity()) {
        throw new BookingException(
                "Not enough tickets available");
    }

    // Get the local user associated with the authenticated Keycloak user
    User user = getCurrentUser();

    // Reserve the requested tickets
    event.setAvailableTickets(
            event.getAvailableTickets() - request.getQuantity()
    );

    // Save the updated ticket inventory
    eventRepository.save(event);

    // Create the booking entity
    Booking booking = new Booking();

    // Associate the booking with the current user
    booking.setUser(user);

    // Associate the booking with the selected event
    booking.setEvent(event);

    // Store the requested quantity
    booking.setQuantity(request.getQuantity());

    // Store the selected seats
    booking.setSelectedSeats(request.getSelectedSeats());

    // Booking starts in the payment-pending state
    LocalDateTime now = LocalDateTime.now();

    // Set the initial booking status
    booking.setStatus(BookingStatus.PENDING_PAYMENT);

    // Store when the booking was created
    booking.setBookingDate(now);

    // Give the user 10 minutes to complete payment
    booking.setExpiresAt(now.plusMinutes(10));

    // Save the booking first so it receives its database ID
    Booking savedBooking = bookingRepository.save(booking);

    // Hold every selected seat for this booking
    for (String seatNumber : request.getSelectedSeats()) {
        seatService.holdSeat(
                event.getId(),
                seatNumber,
                savedBooking
        );
    }

    // Create Razorpay order and receive Checkout details
    PaymentOrderResponse paymentResponse =
            paymentService.createPayment(savedBooking);

    // Build the API response
    BookingResponse response = new BookingResponse();

    // Set booking ID in the response
    response.setId(savedBooking.getId());

    // Set event ID in the response
    response.setEventId(savedBooking.getEvent().getId());

    // Set quantity in the response
    response.setQuantity(savedBooking.getQuantity());

    // Set selected seats in the response
    response.setSelectedSeats(savedBooking.getSelectedSeats());

    // Set booking status in the response
    response.setStatus(savedBooking.getStatus());

    // Include Razorpay Checkout details
    response.setPayment(paymentResponse);

    return response;
}


    // Update an existing confirmed booking

// Update an existing confirmed booking
@Transactional
public BookingResponse updateBooking(
        Long id,
        BookingUpdateRequest request) {

    // Get the currently authenticated user
    User user = getCurrentUser();

    // Initial lookup: discover which event this booking belongs to
    Booking initialBooking = bookingRepository.findByIdAndUserId(
            id,
            user.getId()
    ).orElseThrow(() ->
            new BookingNotFoundException(
                    "Booking not found with id: " + id));
    // Reject non-confirmed bookings before accessing their event
if (initialBooking.getStatus() != BookingStatus.CONFIRMED) {
    throw new BookingException("Only confirmed bookings can be updated");
}

    // Step 1: Lock the Event first
    Event event = eventRepository.findByIdWithLock(
            initialBooking.getEvent().getId()
    ).orElseThrow(() ->
            new EventNotFoundException(
                    "Event not found with id: "
                            + initialBooking.getEvent().getId()));

    // Step 2: Lock the Booking after locking the Event
    Booking booking = bookingRepository.findByIdAndUserIdWithLock(
            id,
            user.getId()
    ).orElseThrow(() ->
            new BookingNotFoundException(
                    "Booking not found with id: " + id));

    // Check status after acquiring the booking lock
    if (booking.getStatus() != BookingStatus.CONFIRMED) {
        throw new BookingException(
                "Only confirmed bookings can be updated");
    }

    // Do not allow modifications after the event has started
    if (!event.getEventDate().isAfter(LocalDateTime.now())) {
        throw new BookingException(
                "Booking cannot be updated after the event has started");
    }

    // Quantity must match the number of selected seats
    if (request.getQuantity() != request.getSelectedSeats().size()) {
        throw new BookingException(
                "Number of tickets must match selected seats");
    }

    // Prevent duplicate seats
    if (request.getSelectedSeats().size() !=
            new HashSet<>(request.getSelectedSeats()).size()) {

        throw new BookingException(
                "Duplicate seats are not allowed");
    }

    // Validate seat format
    validateSeats(request.getSelectedSeats());

    // Calculate how many additional or fewer tickets are needed
    int quantityDifference =
            request.getQuantity() - booking.getQuantity();

    // Make sure the event has enough tickets for an increase
    if (quantityDifference > event.getAvailableTickets()) {
        throw new BookingException(
                "Not enough tickets available");
    }

    // Update the actual seat records
    seatService.updateSeats(
            booking,
            request.getSelectedSeats()
    );

    // Adjust event inventory according to the quantity difference
    event.setAvailableTickets(
            event.getAvailableTickets() - quantityDifference
    );

    // Save updated inventory
    eventRepository.save(event);

    // Update booking quantity
    booking.setQuantity(request.getQuantity());

    // Update selected seats
    booking.setSelectedSeats(request.getSelectedSeats());

    // Save updated booking
    Booking updatedBooking =
            bookingRepository.save(booking);

    // Build response
    BookingResponse response = new BookingResponse();

    // Return booking ID
    response.setId(updatedBooking.getId());

    // Return event ID
    response.setEventId(updatedBooking.getEvent().getId());

    // Return updated quantity
    response.setQuantity(updatedBooking.getQuantity());

    // Return updated seats
    response.setSelectedSeats(updatedBooking.getSelectedSeats());

    // Return booking status
    response.setStatus(updatedBooking.getStatus());

    return response;
}



    // Get one booking belonging to the logged-in user
    public BookingDetailsResponse getBookingById(Long id) {

        // Get the current authenticated user
        User user = getCurrentUser();

        // Find only that user's booking
        Booking booking = bookingRepository.findByIdAndUserId(
                id,
                user.getId()
        ).orElseThrow(() ->
                new BookingNotFoundException(
                        "Booking not found with id: " + id));

        // Get event information
        Event event = booking.getEvent();

        // Build detailed booking response
        BookingDetailsResponse response = new BookingDetailsResponse();

        response.setBookingId(booking.getId());

        response.setEventId(event.getId());
        response.setEventTitle(event.getTitle());
        response.setEventDate(event.getEventDate());
        response.setLocation(event.getLocation());

        response.setQuantity(booking.getQuantity());
        response.setSelectedSeats(booking.getSelectedSeats());

        response.setStatus(booking.getStatus());
        response.setBookingDate(booking.getBookingDate());

        return response;
    }


    // Get all bookings belonging to the logged-in user
    public List<BookingDetailsResponse> getMyBookings() {

        // Get the current authenticated user
        User user = getCurrentUser();

        // Retrieve all bookings belonging to that user
        List<Booking> bookings =
                bookingRepository.findByUserId(user.getId());

        // Convert entities into response DTOs
        return bookings.stream()
                .map(booking -> {

                    // Get event information
                    Event event = booking.getEvent();

                    // Create response object
                    BookingDetailsResponse response =
                            new BookingDetailsResponse();

                    response.setBookingId(booking.getId());

                    response.setEventId(event.getId());
                    response.setEventTitle(event.getTitle());
                    response.setEventDate(event.getEventDate());
                    response.setLocation(event.getLocation());

                    response.setQuantity(booking.getQuantity());
                    response.setSelectedSeats(booking.getSelectedSeats());

                    response.setStatus(booking.getStatus());
                    response.setBookingDate(booking.getBookingDate());

                    return response;
                })
                .toList();
    }


    
@Transactional
public BookingResponse confirmPayment(Long id,PaymentVerificationRequest request) {

    // Get the currently authenticated user
    User user = getCurrentUser();

    // First read: discover which event this booking belongs to
    Booking initialBooking = bookingRepository.findByIdAndUserId(
            id,
            user.getId()
    ).orElseThrow(() ->
            new BookingNotFoundException(
                    "Booking not found with id: " + id));

    // Lock the event first to maintain a consistent lock order
    eventRepository.findByIdWithLock(
            initialBooking.getEvent().getId()
    ).orElseThrow(() ->
            new EventNotFoundException(
                    "Event not found with id: "
                            + initialBooking.getEvent().getId()));

    // Second read: acquire the actual booking lock
    Booking booking = bookingRepository.findByIdAndUserIdWithLock(
            id,
            user.getId()
    ).orElseThrow(() ->
            new BookingNotFoundException(
                    "Booking not found with id: " + id));

    entityManager.refresh(booking, LockModeType.PESSIMISTIC_WRITE);

    // Recheck status after acquiring the lock
    if (booking.getStatus() != BookingStatus.PENDING_PAYMENT) {
        throw new BookingException(
                "Only pending bookings can be confirmed");
    }

    // Reject confirmation if the booking has already expired
if (!booking.getExpiresAt().isAfter(LocalDateTime.now())) {
    throw new BookingException(
            "Booking has expired and cannot be confirmed");
}

    // Confirm the associated payment
    // Verify Razorpay payment before confirming the booking
paymentService.confirmPayment(booking.getId(), request);

    // Convert held seats into booked seats
    seatService.bookSeats(booking);

    // Update booking status
    booking.setStatus(BookingStatus.CONFIRMED);

    // Save the confirmed booking
    Booking savedBooking = bookingRepository.save(booking);

    // Build the API response
    BookingResponse response = new BookingResponse();
    response.setId(savedBooking.getId());
    response.setEventId(savedBooking.getEvent().getId());
    response.setQuantity(savedBooking.getQuantity());
    response.setSelectedSeats(savedBooking.getSelectedSeats());
    response.setStatus(savedBooking.getStatus());

    return response;
}


   
// Cancel a confirmed booking, refund payment, and release tickets

// Cancel a confirmed booking, refund payment, and release tickets
public void cancelBooking(Long id) {

    // Get the currently authenticated user
    User user = getCurrentUser();
    cancellationPreparationService.prepareCancellation(id, user.getId());

    // Load persisted refund data in a short read-only transaction.
    RefundRequest refundRequest = refundPaymentLoader.loadForRefund(id);

    // This call runs after the preparation and loader transactions have returned.
    RazorpayRefundResult refundResult;
    try {
        refundResult = razorpayRefundClient.createRefund(refundRequest);
    } catch (RazorpayRefundRejectedException rejection) {
        try {
            refundFinalizationService.finalizeRefund(
                    id, RefundStatus.FAILED, null);
        } catch (RuntimeException finalizationFailure) {
            rejection.addSuppressed(finalizationFailure);
        }
        throw rejection;
    } catch (RazorpayRefundOutcomeUnknownException unknownOutcome) {
        // Keep the existing prepared PENDING state and idempotency key unchanged.
        throw unknownOutcome;
    }

    refundFinalizationService.finalizeRefund(
            id,
            refundResult.status(),
            refundResult.refundId());
}




    // Validate seat format
    private void validateSeats(List<String> seats) {

        // Check every selected seat
        for (String seat : seats) {

            // Allow seats A1-J50
            if (!seat.matches("[A-J](?:[1-9]|[1-4][0-9]|50)")) {
                throw new BookingException(
                        "Invalid seat: " + seat);
            }
        }
    }


    // Get the local user corresponding to the authenticated Keycloak user
    private User getCurrentUser() {

        // Get the current Spring Security authentication
        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        // Extract the JWT from the authentication object
        Jwt jwt = (Jwt) authentication.getPrincipal();

        // Extract the Keycloak user ID
        String keycloakId = jwt.getSubject();

        // Extract the Keycloak username
        String username = jwt.getClaimAsString("preferred_username");

        // Extract the Keycloak email
        String email = jwt.getClaimAsString("email");

        // Find or create the corresponding local user
        return userService.getOrCreateUser(
                keycloakId,
                username,
                email
        );
    }


    // Find pending bookings whose payment window has expired
    // Find pending bookings whose payment window has expired


public void expirePendingBookings() {

    // Capture one expiry cutoff for this scheduler execution
    LocalDateTime now = LocalDateTime.now();

    // Find expired booking candidates without acquiring locks
    List<Booking> expiredBookings =
            bookingRepository.findByStatusAndExpiresAtBefore(
                    BookingStatus.PENDING_PAYMENT,
                    now
            );

    expiredBookings.stream()
            .map(Booking::getId)
            .sorted()
            .forEach(bookingId ->
                    bookingExpirationService.expireBooking(bookingId, now));
}

}
