package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.dto.BookingCreateRequest;
import com.vignesh.eventticketingsystem.dto.BookingResponse;
import com.vignesh.eventticketingsystem.dto.BookingUpdateRequest;
import com.vignesh.eventticketingsystem.dto.RefundRequest;
import com.vignesh.eventticketingsystem.dto.RazorpayRefundResult;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.doAnswer;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.entity.RefundStatus;
import com.vignesh.eventticketingsystem.entity.User;

import com.vignesh.eventticketingsystem.exception.BookingException;
import com.vignesh.eventticketingsystem.exception.BookingNotFoundException;
import com.vignesh.eventticketingsystem.exception.RazorpayRefundOutcomeUnknownException;
import com.vignesh.eventticketingsystem.exception.RazorpayRefundRejectedException;

import com.vignesh.eventticketingsystem.repository.BookingRepository;
import com.vignesh.eventticketingsystem.repository.EventRepository;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertSame;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.test.util.ReflectionTestUtils;

import com.vignesh.eventticketingsystem.dto.PaymentVerificationRequest;


@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    @BeforeEach
    void injectEntityManagerMock() {
        ReflectionTestUtils.setField(bookingService, "entityManager", entityManager);
    }

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private EventRepository eventRepository;

    @Mock
    private UserService userService;

    @Mock
    private PaymentService paymentService;

    @Mock
    private BookingExpirationService bookingExpirationService;

    @Mock
    private BookingCancellationPreparationService cancellationPreparationService;

    @Mock
    private RefundPaymentLoader refundPaymentLoader;

    @Mock
    private RazorpayRefundClient razorpayRefundClient;

    @Mock
    private RefundFinalizationService refundFinalizationService;

    @Mock
    private SeatService seatService;

    @Mock
    private EntityManager entityManager;

    @InjectMocks
    private BookingService bookingService;


    // =========================================================
    // CREATE BOOKING TESTS
    // =========================================================

    @Test
    void createBooking_shouldThrowException_whenQuantityDoesNotMatchSeats() {

        // Mock the event lookup because BookingService performs it first
        Event event = new Event();
        event.setId(2L);
        event.setAvailableTickets(500);

        when(eventRepository.findByIdWithLock(2L))
                .thenReturn(Optional.of(event));

        // Create an invalid booking request: quantity = 3, but only 2 seats
        BookingCreateRequest request = new BookingCreateRequest();
        request.setEventId(2L);
        request.setQuantity(3);
        request.setSelectedSeats(
                List.of("A1", "A2")
        );

        // Verify that the business rule rejects the request
        assertThrows(
                BookingException.class,
                () -> bookingService.createBooking(request)
        );
    }


    @Test
    void createBooking_shouldThrowException_whenDuplicateSeatsSelected() {

        // Mock the event lookup because the service checks the event first
        Event event = new Event();
        event.setId(2L);
        event.setAvailableTickets(500);

        when(eventRepository.findByIdWithLock(2L))
                .thenReturn(Optional.of(event));

        // Create a booking with the same seat selected twice
        BookingCreateRequest request = new BookingCreateRequest();
        request.setEventId(2L);
        request.setQuantity(2);
        request.setSelectedSeats(
                List.of("A1", "A1")
        );

        // Verify that duplicate seats are rejected
        assertThrows(
                BookingException.class,
                () -> bookingService.createBooking(request)
        );
    }


    @Test
    void createBooking_shouldThrowException_whenInvalidSeatSelected() {

        // Mock the event lookup because the service checks the event first
        Event event = new Event();
        event.setId(2L);
        event.setAvailableTickets(500);

        when(eventRepository.findByIdWithLock(2L))
                .thenReturn(Optional.of(event));

        // A51 is invalid because our seats only go from A1 to A50
        BookingCreateRequest request = new BookingCreateRequest();
        request.setEventId(2L);
        request.setQuantity(1);
        request.setSelectedSeats(
                List.of("A51")
        );

        // Verify that the invalid seat is rejected
        assertThrows(
                BookingException.class,
                () -> bookingService.createBooking(request)
        );
    }


    @Test
    void createBooking_shouldThrowException_whenNotEnoughTicketsAvailable() {

        // Mock an event with only 2 tickets available
        Event event = new Event();
        event.setId(2L);
        event.setAvailableTickets(2);

        when(eventRepository.findByIdWithLock(2L))
                .thenReturn(Optional.of(event));

        // Request 3 tickets even though only 2 are available
        BookingCreateRequest request = new BookingCreateRequest();
        request.setEventId(2L);
        request.setQuantity(3);
        request.setSelectedSeats(
                List.of("A1", "A2", "A3")
        );

        // Verify that the booking is rejected
        assertThrows(
                BookingException.class,
                () -> bookingService.createBooking(request)
        );
    }


    @Test
void createBooking_shouldThrowException_whenSeatAlreadyBooked() {

    // Create an event with available tickets
    Event event = new Event();
    event.setId(2L);
    event.setAvailableTickets(500);

    when(eventRepository.findByIdWithLock(2L))
            .thenReturn(Optional.of(event));

    // Create fake JWT authentication
    Jwt jwt = Jwt.withTokenValue("test-token")
            .header("alg", "none")
            .claim("sub", "test-keycloak-id")
            .claim("preferred_username", "testuser")
            .claim("email", "test@example.com")
            .build();

    Authentication authentication =
            new JwtAuthenticationToken(jwt);

    SecurityContext securityContext =
            SecurityContextHolder.createEmptyContext();

    securityContext.setAuthentication(authentication);

    SecurityContextHolder.setContext(securityContext);

    // Return the local user for the authenticated Keycloak user
    User user = new User();
    user.setId(1L);
    user.setKeycloakId("test-keycloak-id");

    when(userService.getOrCreateUser(
            "test-keycloak-id",
            "testuser",
            "test@example.com"
    )).thenReturn(user);

    // Booking that will be saved before seats are held
    Booking savedBooking = new Booking();
    savedBooking.setId(200L);

    when(bookingRepository.save(any(Booking.class)))
            .thenReturn(savedBooking);

    // Simulate SeatService rejecting the already-held/booked seat
    doThrow(new RuntimeException("Seat is not available: A1"))
            .when(seatService)
            .holdSeat(
                    eq(2L),
                    eq("A1"),
                    any(Booking.class)
            );

    BookingCreateRequest request = new BookingCreateRequest();
    request.setEventId(2L);
    request.setQuantity(1);
    request.setSelectedSeats(List.of("A1"));

    // The seat service should reject the booking
    assertThrows(
            RuntimeException.class,
            () -> bookingService.createBooking(request)
    );

    // Verify that BookingService attempted to hold the seat
    verify(seatService).holdSeat(
            eq(2L),
            eq("A1"),
            any(Booking.class)
    );
}


    @Test
void createBooking_shouldCreateBooking_whenRequestIsValid() {

    // Create a fake JWT representing an authenticated Keycloak user
    Jwt jwt = Jwt.withTokenValue("fake-token")
            .header("alg", "none")
            .subject("keycloak-user-123")
            .claim("preferred_username", "testuser")
            .claim("email", "testuser@example.com")
            .build();

    // Create a fake Authentication object
    Authentication authentication = mock(Authentication.class);

    // Make Spring Security return the fake JWT
    when(authentication.getPrincipal())
            .thenReturn(jwt);

    // Put the fake authentication into the SecurityContext
    SecurityContextHolder.getContext()
            .setAuthentication(authentication);

    // Mock an event with enough tickets
    Event event = new Event();
    event.setId(2L);
    event.setAvailableTickets(500);

    // Return the event when BookingService looks it up
    when(eventRepository.findByIdWithLock(2L))
            .thenReturn(Optional.of(event));

    

    // Mock the local user associated with the authenticated Keycloak user
    User user = new User();
    user.setId(101L);
    user.setName("testuser");

    when(userService.getOrCreateUser(
            "keycloak-user-123",
            "testuser",
            "testuser@example.com"
    )).thenReturn(user);

    // Create a valid booking request
    BookingCreateRequest request = new BookingCreateRequest();
    request.setEventId(2L);
    request.setQuantity(2);
    request.setSelectedSeats(
            List.of("A1", "A2")
    );

    // Mock the booking save operation
    Booking savedBooking = new Booking();
    savedBooking.setId(200L);
    savedBooking.setUser(user);
    savedBooking.setEvent(event);
    savedBooking.setQuantity(2);
    savedBooking.setSelectedSeats(
            List.of("A1", "A2")
    );
    savedBooking.setStatus(BookingStatus.PENDING_PAYMENT);

    when(bookingRepository.save(any(Booking.class)))
            .thenReturn(savedBooking);

    // Execute the method we are testing
    BookingResponse response =
            bookingService.createBooking(request);

    // Verify the returned booking information
    assertEquals(200L, response.getId());
    assertEquals(2L, response.getEventId());
    assertEquals(2, response.getQuantity());

    assertEquals(
            BookingStatus.PENDING_PAYMENT,
            response.getStatus()
    );

    // Verify that ticket inventory was reduced
    assertEquals(498, event.getAvailableTickets());

    // Verify that the event and booking were saved
    verify(eventRepository).save(event);
    verify(bookingRepository).save(any(Booking.class));

    // Verify that each selected seat was sent to SeatService
    verify(seatService).holdSeat(
            2L,
            "A1",
            savedBooking
    );

    verify(seatService).holdSeat(
            2L,
            "A2",
            savedBooking
    );

    // Verify that a payment was created
    verify(paymentService).createPayment(savedBooking);
}


    // =========================================================
    // CONFIRM PAYMENT TESTS
    // =========================================================

    @Test
void confirmPayment_shouldConfirmBooking_whenPaymentIsPending() {

    // 1. Create fake JWT authentication
    Jwt jwt = Jwt.withTokenValue("fake-token")
            .header("alg", "none")
            .subject("keycloak-user-123")
            .claim("preferred_username", "testuser")
            .claim("email", "testuser@example.com")
            .build();

    Authentication authentication = mock(Authentication.class);
    when(authentication.getPrincipal()).thenReturn(jwt);

    SecurityContextHolder.getContext().setAuthentication(authentication);

    // 2. Create the authenticated local user
    User user = new User();
    user.setId(101L);
    user.setName("testuser");

    when(userService.getOrCreateUser(
            "keycloak-user-123",
            "testuser",
            "testuser@example.com"
    )).thenReturn(user);

    // 3. Create the event
    Event event = new Event();
    event.setId(2L);

    // 4. Create a pending booking
    Booking booking = new Booking();
    booking.setId(200L);
    booking.setUser(user);
    booking.setEvent(event);
    booking.setQuantity(2);
    booking.setSelectedSeats(List.of("A1", "A2"));
    booking.setStatus(BookingStatus.PENDING_PAYMENT);
    booking.setExpiresAt(LocalDateTime.now().plusMinutes(5));

    // 5. Initial booking lookup
    when(bookingRepository.findByIdAndUserId(200L, 101L))
            .thenReturn(Optional.of(booking));

    // 6. Lock the event
    when(eventRepository.findByIdWithLock(2L))
            .thenReturn(Optional.of(event));

    // 7. Lock the booking
    when(bookingRepository.findByIdAndUserIdWithLock(200L, 101L))
            .thenReturn(Optional.of(booking));

    when(bookingRepository.save(booking)).thenReturn(booking);

    // 8. Create payment verification request
    PaymentVerificationRequest request = new PaymentVerificationRequest();
    request.setRazorpayPaymentId("test-payment-id");
    request.setRazorpayOrderId("test-order-id");
    request.setRazorpaySignature("test-signature");

    // 9. Execute confirmation
    BookingResponse response = bookingService.confirmPayment(200L, request);

    // 10. Verify payment and seat confirmation
    verify(paymentService).confirmPayment(200L, request);
    verify(seatService).bookSeats(booking);

    InOrder lockOrder = inOrder(
            bookingRepository, eventRepository, entityManager, paymentService);
    lockOrder.verify(bookingRepository).findByIdAndUserId(200L, 101L);
    lockOrder.verify(eventRepository).findByIdWithLock(2L);
    lockOrder.verify(bookingRepository).findByIdAndUserIdWithLock(200L, 101L);
    lockOrder.verify(entityManager)
            .refresh(booking, LockModeType.PESSIMISTIC_WRITE);
    lockOrder.verify(paymentService).confirmPayment(200L, request);

    assertEquals(BookingStatus.CONFIRMED, booking.getStatus());

    // 11. Verify response
    assertEquals(200L, response.getId());
    assertEquals(2, response.getQuantity());
    assertEquals(BookingStatus.CONFIRMED, response.getStatus());

    verify(bookingRepository).save(booking);
}


   @Test
void confirmPayment_shouldThrowException_whenBookingIsAlreadyConfirmed() {

    // 1. Create fake JWT authentication
    Jwt jwt = Jwt.withTokenValue("fake-token")
            .header("alg", "none")
            .subject("keycloak-user-123")
            .claim("preferred_username", "testuser")
            .claim("email", "testuser@example.com")
            .build();

    Authentication authentication = mock(Authentication.class);
    when(authentication.getPrincipal()).thenReturn(jwt);

    SecurityContextHolder.getContext().setAuthentication(authentication);

    // 2. Create authenticated local user
    User user = new User();
    user.setId(101L);
    user.setName("testuser");

    when(userService.getOrCreateUser(
            "keycloak-user-123",
            "testuser",
            "testuser@example.com"
    )).thenReturn(user);

    // 3. Create event
    Event event = new Event();
    event.setId(2L);

    // 4. Create an already-confirmed booking
    Booking booking = new Booking();
    booking.setId(200L);
    booking.setUser(user);
    booking.setEvent(event);
    booking.setStatus(BookingStatus.CONFIRMED);

    // 5. Initial booking lookup
    when(bookingRepository.findByIdAndUserId(200L, 101L))
            .thenReturn(Optional.of(booking));

    // 6. Lock the event
    when(eventRepository.findByIdWithLock(2L))
            .thenReturn(Optional.of(event));

    // 7. Lock the booking
    when(bookingRepository.findByIdAndUserIdWithLock(200L, 101L))
            .thenReturn(Optional.of(booking));

    // 8. Create request
    PaymentVerificationRequest request = new PaymentVerificationRequest();

    // 9. Confirmation must fail
    assertThrows(
            BookingException.class,
            () -> bookingService.confirmPayment(200L, request)
    );

    // 10. Payment must never be confirmed
    verify(paymentService, never())
            .confirmPayment(eq(200L), any(PaymentVerificationRequest.class));
}


@Test
void confirmPayment_shouldRejectBookingRefreshedAsCancelled() {
    Jwt jwt = Jwt.withTokenValue("fake-token")
            .header("alg", "none")
            .subject("keycloak-user-123")
            .claim("preferred_username", "testuser")
            .claim("email", "testuser@example.com")
            .build();
    Authentication authentication = mock(Authentication.class);
    when(authentication.getPrincipal()).thenReturn(jwt);
    SecurityContextHolder.getContext().setAuthentication(authentication);

    User user = new User();
    user.setId(101L);
    when(userService.getOrCreateUser(
            "keycloak-user-123", "testuser", "testuser@example.com"))
            .thenReturn(user);

    Event event = new Event();
    event.setId(2L);
    Booking booking = new Booking();
    booking.setId(200L);
    booking.setUser(user);
    booking.setEvent(event);
    booking.setStatus(BookingStatus.PENDING_PAYMENT);
    booking.setExpiresAt(LocalDateTime.now().plusMinutes(5));

    when(bookingRepository.findByIdAndUserId(200L, 101L))
            .thenReturn(Optional.of(booking));
    when(eventRepository.findByIdWithLock(2L)).thenReturn(Optional.of(event));
    when(bookingRepository.findByIdAndUserIdWithLock(200L, 101L))
            .thenReturn(Optional.of(booking));
    doAnswer(invocation -> {
        booking.setStatus(BookingStatus.CANCELLED);
        return null;
    }).when(entityManager).refresh(booking, LockModeType.PESSIMISTIC_WRITE);

    assertThrows(BookingException.class,
            () -> bookingService.confirmPayment(
                    200L, new PaymentVerificationRequest()));

    InOrder order = inOrder(bookingRepository, eventRepository, entityManager);
    order.verify(bookingRepository).findByIdAndUserId(200L, 101L);
    order.verify(eventRepository).findByIdWithLock(2L);
    order.verify(bookingRepository).findByIdAndUserIdWithLock(200L, 101L);
    order.verify(entityManager)
            .refresh(booking, LockModeType.PESSIMISTIC_WRITE);
    verify(paymentService, never()).confirmPayment(
            eq(200L), any(PaymentVerificationRequest.class));
}


   @Test
void confirmPayment_shouldThrowException_whenBookingBelongsToAnotherUser() {

    // 1. Create fake JWT authentication
    Jwt jwt = Jwt.withTokenValue("fake-token")
            .header("alg", "none")
            .subject("keycloak-user-123")
            .claim("preferred_username", "testuser")
            .claim("email", "testuser@example.com")
            .build();

    Authentication authentication = mock(Authentication.class);
    when(authentication.getPrincipal()).thenReturn(jwt);

    SecurityContextHolder.getContext().setAuthentication(authentication);

    // 2. Create authenticated local user
    User user = new User();
    user.setId(101L);
    user.setName("testuser");

    when(userService.getOrCreateUser(
            "keycloak-user-123",
            "testuser",
            "testuser@example.com"
    )).thenReturn(user);

    // 3. Booking does not belong to the authenticated user
    when(bookingRepository.findByIdAndUserId(200L, 101L))
            .thenReturn(Optional.empty());

    // 4. Create request
    PaymentVerificationRequest request = new PaymentVerificationRequest();

    // 5. Verify access is rejected
    assertThrows(
            BookingNotFoundException.class,
            () -> bookingService.confirmPayment(200L, request)
    );

    // 6. No payment confirmation or locking should happen
    verify(paymentService, never())
            .confirmPayment(eq(200L), any(PaymentVerificationRequest.class));

    verify(eventRepository, never()).findByIdWithLock(anyLong());

    verify(bookingRepository, never())
            .findByIdAndUserIdWithLock(anyLong(), anyLong());
}


    // =========================================================
    // CANCEL BOOKING TESTS
    // =========================================================

    @Test
    void cancelBooking_shouldOrchestratePendingRefundInRequiredOrder() {
        RefundRequest refundRequest = authenticateCancelUserAndPrepareRequest();
        RazorpayRefundResult result = new RazorpayRefundResult(
                "rfnd_pending", RefundStatus.PENDING);
        when(razorpayRefundClient.createRefund(refundRequest)).thenReturn(result);

        bookingService.cancelBooking(200L);

        InOrder order = inOrder(
                cancellationPreparationService,
                refundPaymentLoader,
                razorpayRefundClient,
                refundFinalizationService);
        order.verify(cancellationPreparationService).prepareCancellation(200L, 101L);
        order.verify(refundPaymentLoader).loadForRefund(200L);
        order.verify(razorpayRefundClient).createRefund(refundRequest);
        order.verify(refundFinalizationService).finalizeRefund(
                200L, RefundStatus.PENDING, "rfnd_pending");
        verify(seatService, never()).releaseSeats(any(Booking.class));
    }

    @Test
    void cancelBooking_shouldFinalizeProcessedRefundResult() {
        RefundRequest refundRequest = authenticateCancelUserAndPrepareRequest();
        when(razorpayRefundClient.createRefund(refundRequest)).thenReturn(
                new RazorpayRefundResult("rfnd_processed", RefundStatus.PROCESSED));

        bookingService.cancelBooking(200L);

        verify(refundFinalizationService).finalizeRefund(
                200L, RefundStatus.PROCESSED, "rfnd_processed");
    }

    @Test
    void cancelBooking_shouldFinalizeFailedRefundResult() {
        RefundRequest refundRequest = authenticateCancelUserAndPrepareRequest();
        when(razorpayRefundClient.createRefund(refundRequest)).thenReturn(
                new RazorpayRefundResult("rfnd_failed", RefundStatus.FAILED));

        bookingService.cancelBooking(200L);

        verify(refundFinalizationService).finalizeRefund(
                200L, RefundStatus.FAILED, "rfnd_failed");
    }

    @Test
    void cancelBooking_shouldFinalizeDefiniteRejectionAndRethrowOriginalException() {
        RefundRequest refundRequest = authenticateCancelUserAndPrepareRequest();
        RazorpayRefundRejectedException rejection =
                new RazorpayRefundRejectedException(400, "rejected");
        when(razorpayRefundClient.createRefund(refundRequest)).thenThrow(rejection);

        RazorpayRefundRejectedException thrown = assertThrows(
                RazorpayRefundRejectedException.class,
                () -> bookingService.cancelBooking(200L));

        assertSame(rejection, thrown);
        InOrder order = inOrder(
                cancellationPreparationService,
                refundPaymentLoader,
                razorpayRefundClient,
                refundFinalizationService);
        order.verify(cancellationPreparationService).prepareCancellation(200L, 101L);
        order.verify(refundPaymentLoader).loadForRefund(200L);
        order.verify(razorpayRefundClient).createRefund(refundRequest);
        order.verify(refundFinalizationService).finalizeRefund(
                200L, RefundStatus.FAILED, null);
    }

    @Test
    void cancelBooking_shouldPropagateUnknownOutcomeWithoutFinalization() {
        RefundRequest refundRequest = authenticateCancelUserAndPrepareRequest();
        RazorpayRefundOutcomeUnknownException unknown =
                new RazorpayRefundOutcomeUnknownException("unknown", null);
        when(razorpayRefundClient.createRefund(refundRequest)).thenThrow(unknown);

        RazorpayRefundOutcomeUnknownException thrown = assertThrows(
                RazorpayRefundOutcomeUnknownException.class,
                () -> bookingService.cancelBooking(200L));

        assertSame(unknown, thrown);
        verify(refundFinalizationService, never())
                .finalizeRefund(anyLong(), any(RefundStatus.class), any());
    }

    @Test
    void cancelBooking_shouldNotCallRazorpayWhenPreparationFails() {
        authenticateCancelUser();
        BookingException preparationFailure = new BookingException("preparation failed");
        doThrow(preparationFailure).when(cancellationPreparationService)
                .prepareCancellation(200L, 101L);

        BookingException thrown = assertThrows(
                BookingException.class,
                () -> bookingService.cancelBooking(200L));

        assertSame(preparationFailure, thrown);
        verify(refundPaymentLoader, never()).loadForRefund(anyLong());
        verify(razorpayRefundClient, never()).createRefund(any(RefundRequest.class));
    }

    @Test
    void cancelBooking_shouldNotCallRazorpayWhenRefundDataLoadingFails() {
        RefundRequest refundRequest = authenticateCancelUserAndPrepareRequest();
        BookingException loaderFailure = new BookingException("loader failed");
        when(refundPaymentLoader.loadForRefund(200L)).thenThrow(loaderFailure);

        BookingException thrown = assertThrows(
                BookingException.class,
                () -> bookingService.cancelBooking(200L));

        assertSame(loaderFailure, thrown);
        verify(cancellationPreparationService).prepareCancellation(200L, 101L);
        verify(razorpayRefundClient, never()).createRefund(any(RefundRequest.class));
    }

    private RefundRequest authenticateCancelUserAndPrepareRequest() {
        authenticateCancelUser();
        RefundRequest refundRequest = new RefundRequest(
                "pay_test_123", new java.math.BigDecimal("12.34"), "refund_key_123456");
        when(refundPaymentLoader.loadForRefund(200L)).thenReturn(refundRequest);
        return refundRequest;
    }

    private void authenticateCancelUser() {
        Jwt jwt = Jwt.withTokenValue("fake-token")
                .header("alg", "none")
                .subject("keycloak-user-123")
                .claim("preferred_username", "testuser")
                .claim("email", "testuser@example.com")
                .build();
        Authentication authentication = mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(jwt);
        SecurityContextHolder.getContext().setAuthentication(authentication);

        User user = new User();
        user.setId(101L);
        when(userService.getOrCreateUser(
                "keycloak-user-123", "testuser", "testuser@example.com"))
                .thenReturn(user);
    }

    // =========================================================
// EXPIRE PENDING BOOKING TESTS
// =========================================================

@Test
void expirePendingBookings_shouldDelegateEachCandidateInStableOrder() {
    Booking laterCandidate = new Booking();
    laterCandidate.setId(202L);
    Booking earlierCandidate = new Booking();
    earlierCandidate.setId(200L);
    when(bookingRepository.findByStatusAndExpiresAtBefore(
            eq(BookingStatus.PENDING_PAYMENT), any(LocalDateTime.class)))
            .thenReturn(List.of(laterCandidate, earlierCandidate));

    bookingService.expirePendingBookings();

    InOrder order = inOrder(bookingExpirationService);
    order.verify(bookingExpirationService)
            .expireBooking(eq(200L), any(LocalDateTime.class));
    order.verify(bookingExpirationService)
            .expireBooking(eq(202L), any(LocalDateTime.class));
    verify(bookingRepository).findByStatusAndExpiresAtBefore(
            eq(BookingStatus.PENDING_PAYMENT), any(LocalDateTime.class));
}


@Test
void expirePendingBookings_shouldStopAfterCandidateFailureWithoutWrappingIt() {
    Booking first = new Booking();
    first.setId(200L);
    Booking second = new Booking();
    second.setId(201L);
    when(bookingRepository.findByStatusAndExpiresAtBefore(
            eq(BookingStatus.PENDING_PAYMENT), any(LocalDateTime.class)))
            .thenReturn(List.of(first, second));
    doAnswer(invocation -> {
        if (invocation.getArgument(0, Long.class).equals(201L)) {
            throw new BookingException("candidate failure");
        }
        return null;
    }).when(bookingExpirationService)
            .expireBooking(anyLong(), any(LocalDateTime.class));

    assertThrows(BookingException.class, bookingService::expirePendingBookings);

    verify(bookingExpirationService)
            .expireBooking(eq(200L), any(LocalDateTime.class));
    verify(bookingExpirationService)
            .expireBooking(eq(201L), any(LocalDateTime.class));
}


    // =========================================================
    // UPDATE BOOKING TESTS
    // =========================================================

    @Test
    void updateBooking_shouldUpdateBooking_whenRequestIsValid() {

        // Create a fake JWT representing the authenticated user
        Jwt jwt = Jwt.withTokenValue("fake-token")
                .header("alg", "none")
                .subject("keycloak-user-123")
                .claim("preferred_username", "testuser")
                .claim("email", "testuser@example.com")
                .build();

        // Create fake authentication
        Authentication authentication = mock(Authentication.class);

        // Return our fake JWT
        when(authentication.getPrincipal())
                .thenReturn(jwt);

        // Put authentication into SecurityContext
        SecurityContextHolder.getContext()
                .setAuthentication(authentication);

        // Create authenticated local user
        User user = new User();
        user.setId(101L);
        user.setName("testuser");

        when(userService.getOrCreateUser(
                "keycloak-user-123",
                "testuser",
                "testuser@example.com"
        )).thenReturn(user);

        // Create event with future date and 10 available tickets
        Event event = new Event();
        event.setId(2L);
        event.setAvailableTickets(10);
        event.setEventDate(
                LocalDateTime.now().plusDays(2)
        );

        // Mock the event lookup performed by updateBooking()
        when(eventRepository.findByIdWithLock(2L))
                .thenReturn(Optional.of(event));

        // Create existing confirmed booking
        Booking booking = new Booking();
        booking.setId(200L);
        booking.setUser(user);
        booking.setEvent(event);
        booking.setQuantity(2);
        booking.setSelectedSeats(
                new ArrayList<>(List.of("A1", "A2"))
        );
        booking.setStatus(BookingStatus.CONFIRMED);

        // Return the user's booking
        when(bookingRepository.findByIdAndUserId(
                200L,
                101L
        )).thenReturn(Optional.of(booking));

        when(bookingRepository.findByIdAndUserIdWithLock(200L, 101L))
        .thenReturn(Optional.of(booking));

        

        // Create update request
        BookingUpdateRequest request = new BookingUpdateRequest();
        request.setQuantity(3);
        request.setSelectedSeats(
                List.of("A1", "A2", "A3")
        );

        // Save should return the updated booking
        when(bookingRepository.save(booking))
                .thenReturn(booking);

        // Execute update
        BookingResponse response =
                bookingService.updateBooking(200L, request);

        // Booking quantity should now be 3
        assertEquals(3, booking.getQuantity());

        // Booking seats should now contain A1,A2,A3
        assertEquals(
                List.of("A1", "A2", "A3"),
                booking.getSelectedSeats()
        );

        // One additional ticket was consumed
        assertEquals(
                9,
                event.getAvailableTickets()
        );

        // Response should contain updated quantity
        assertEquals(
                3,
                response.getQuantity()
        );

        // Event inventory should be saved
        verify(eventRepository).save(event);

        // Updated booking should be saved
        verify(bookingRepository).save(booking);
    }


    @Test
    void updateBooking_shouldThrowException_whenBookingBelongsToAnotherUser() {

        // Create a fake JWT representing the authenticated user
        Jwt jwt = Jwt.withTokenValue("fake-token")
                .header("alg", "none")
                .subject("keycloak-user-123")
                .claim("preferred_username", "testuser")
                .claim("email", "testuser@example.com")
                .build();

        // Create fake authentication
        Authentication authentication = mock(Authentication.class);

        // Return fake JWT
        when(authentication.getPrincipal())
                .thenReturn(jwt);

        // Set authenticated user
        SecurityContextHolder.getContext()
                .setAuthentication(authentication);

        // Create current user
        User user = new User();
        user.setId(101L);

        when(userService.getOrCreateUser(
                "keycloak-user-123",
                "testuser",
                "testuser@example.com"
        )).thenReturn(user);

        // Booking does not belong to current user
        when(bookingRepository.findByIdAndUserId(
                200L,
                101L
        )).thenReturn(Optional.empty());

        

        // Create valid-looking request
        BookingUpdateRequest request = new BookingUpdateRequest();
        request.setQuantity(2);
        request.setSelectedSeats(
                List.of("A1", "A2")
        );

        // Update must be rejected
        assertThrows(
                BookingNotFoundException.class,
                () -> bookingService.updateBooking(200L, request)
        );

        // Nothing should be saved
        verify(bookingRepository, never())
                .save(any(Booking.class));
    }


    @Test
    void updateBooking_shouldThrowException_whenBookingIsNotConfirmed() {

        // Create authenticated user
        Jwt jwt = Jwt.withTokenValue("fake-token")
                .header("alg", "none")
                .subject("keycloak-user-123")
                .claim("preferred_username", "testuser")
                .claim("email", "testuser@example.com")
                .build();

        Authentication authentication = mock(Authentication.class);

        when(authentication.getPrincipal())
                .thenReturn(jwt);

        SecurityContextHolder.getContext()
                .setAuthentication(authentication);

        User user = new User();
        user.setId(101L);

        when(userService.getOrCreateUser(
                "keycloak-user-123",
                "testuser",
                "testuser@example.com"
        )).thenReturn(user);

        // Booking is still waiting for payment
        Booking booking = new Booking();
        booking.setId(200L);
        booking.setUser(user);
        booking.setStatus(BookingStatus.PENDING_PAYMENT);

        when(bookingRepository.findByIdAndUserId(
                200L,
                101L
        )).thenReturn(Optional.of(booking));

        
        BookingUpdateRequest request = new BookingUpdateRequest();
        request.setQuantity(2);
        request.setSelectedSeats(
                List.of("A1", "A2")
        );

        // Pending booking cannot be modified
        assertThrows(
                BookingException.class,
                () -> bookingService.updateBooking(200L, request)
        );

        // Nothing should be saved
        verify(bookingRepository, never())
                .save(any(Booking.class));
    }


    @Test
    void updateBooking_shouldThrowException_whenEventHasStarted() {

        // Create authenticated user
        Jwt jwt = Jwt.withTokenValue("fake-token")
                .header("alg", "none")
                .subject("keycloak-user-123")
                .claim("preferred_username", "testuser")
                .claim("email", "testuser@example.com")
                .build();

        Authentication authentication = mock(Authentication.class);

        when(authentication.getPrincipal())
                .thenReturn(jwt);

        SecurityContextHolder.getContext()
                .setAuthentication(authentication);

        User user = new User();
        user.setId(101L);

        when(userService.getOrCreateUser(
                "keycloak-user-123",
                "testuser",
                "testuser@example.com"
        )).thenReturn(user);

        // Event has already started
        Event event = new Event();
        event.setId(2L);
        event.setEventDate(
                LocalDateTime.now().minusHours(1)
        );

        // Mock the event lookup performed by updateBooking()
        when(eventRepository.findByIdWithLock(2L))
                .thenReturn(Optional.of(event));

        

        Booking booking = new Booking();
        booking.setId(200L);
        booking.setUser(user);
        booking.setEvent(event);
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setQuantity(2);
        booking.setSelectedSeats(
                List.of("A1", "A2")
        );

        when(bookingRepository.findByIdAndUserId(
                200L,
                101L
        )).thenReturn(Optional.of(booking));

        when(bookingRepository.findByIdAndUserIdWithLock(200L, 101L))
        .thenReturn(Optional.of(booking));

        BookingUpdateRequest request = new BookingUpdateRequest();
        request.setQuantity(2);
        request.setSelectedSeats(
                List.of("A3", "A4")
        );

        // Updating a booking for an already-started event is rejected
        assertThrows(
                BookingException.class,
                () -> bookingService.updateBooking(200L, request)
        );

        // Booking must not be saved
        verify(bookingRepository, never())
                .save(any(Booking.class));
    }


    @Test
    void updateBooking_shouldThrowException_whenQuantityDoesNotMatchSeats() {

        // Create authenticated user
        Jwt jwt = Jwt.withTokenValue("fake-token")
                .header("alg", "none")
                .subject("keycloak-user-123")
                .claim("preferred_username", "testuser")
                .claim("email", "testuser@example.com")
                .build();

        Authentication authentication = mock(Authentication.class);

        when(authentication.getPrincipal())
                .thenReturn(jwt);

        SecurityContextHolder.getContext()
                .setAuthentication(authentication);

        User user = new User();
        user.setId(101L);

        when(userService.getOrCreateUser(
                "keycloak-user-123",
                "testuser",
                "testuser@example.com"
        )).thenReturn(user);

        Event event = new Event();
        event.setId(2L);
        event.setEventDate(
                LocalDateTime.now().plusDays(2)
        );

        // Mock the event lookup performed by updateBooking()
        when(eventRepository.findByIdWithLock(2L))
                .thenReturn(Optional.of(event));

        Booking booking = new Booking();
        booking.setId(200L);
        booking.setUser(user);
        booking.setEvent(event);
        booking.setStatus(BookingStatus.CONFIRMED);

        when(bookingRepository.findByIdAndUserId(
                200L,
                101L
        )).thenReturn(Optional.of(booking));

        when(bookingRepository.findByIdAndUserIdWithLock(200L, 101L))
        .thenReturn(Optional.of(booking));

        // Quantity = 3 but only 2 seats
        BookingUpdateRequest request = new BookingUpdateRequest();
        request.setQuantity(3);
        request.setSelectedSeats(
                List.of("A1", "A2")
        );

        assertThrows(
                BookingException.class,
                () -> bookingService.updateBooking(200L, request)
        );

        verify(bookingRepository, never())
                .save(any(Booking.class));
    }


    @Test
    void updateBooking_shouldThrowException_whenSeatsAreDuplicated() {

        // Create authenticated user
        Jwt jwt = Jwt.withTokenValue("fake-token")
                .header("alg", "none")
                .subject("keycloak-user-123")
                .claim("preferred_username", "testuser")
                .claim("email", "testuser@example.com")
                .build();

        Authentication authentication = mock(Authentication.class);

        when(authentication.getPrincipal())
                .thenReturn(jwt);

        SecurityContextHolder.getContext()
                .setAuthentication(authentication);

        User user = new User();
        user.setId(101L);

        when(userService.getOrCreateUser(
                "keycloak-user-123",
                "testuser",
                "testuser@example.com"
        )).thenReturn(user);

        Event event = new Event();
        event.setId(2L);
        event.setEventDate(
                LocalDateTime.now().plusDays(2)
        );

        // Mock the event lookup performed by updateBooking()
        when(eventRepository.findByIdWithLock(2L))
                .thenReturn(Optional.of(event));

        Booking booking = new Booking();
        booking.setId(200L);
        booking.setUser(user);
        booking.setEvent(event);
        booking.setStatus(BookingStatus.CONFIRMED);

        when(bookingRepository.findByIdAndUserId(
                200L,
                101L
        )).thenReturn(Optional.of(booking));

        when(bookingRepository.findByIdAndUserIdWithLock(200L, 101L))
        .thenReturn(Optional.of(booking));

        // A1 appears twice
        BookingUpdateRequest request = new BookingUpdateRequest();
        request.setQuantity(2);
        request.setSelectedSeats(
                List.of("A1", "A1")
        );

        assertThrows(
                BookingException.class,
                () -> bookingService.updateBooking(200L, request)
        );

        verify(bookingRepository, never())
                .save(any(Booking.class));
    }


    @Test
    void updateBooking_shouldThrowException_whenSeatIsInvalid() {

        // Create authenticated user
        Jwt jwt = Jwt.withTokenValue("fake-token")
                .header("alg", "none")
                .subject("keycloak-user-123")
                .claim("preferred_username", "testuser")
                .claim("email", "testuser@example.com")
                .build();

        Authentication authentication = mock(Authentication.class);

        when(authentication.getPrincipal())
                .thenReturn(jwt);

        SecurityContextHolder.getContext()
                .setAuthentication(authentication);

        User user = new User();
        user.setId(101L);

        when(userService.getOrCreateUser(
                "keycloak-user-123",
                "testuser",
                "testuser@example.com"
        )).thenReturn(user);

        Event event = new Event();
        event.setId(2L);
        event.setEventDate(
                LocalDateTime.now().plusDays(2)
        );

        // Mock the event lookup performed by updateBooking()
        when(eventRepository.findByIdWithLock(2L))
                .thenReturn(Optional.of(event));

        Booking booking = new Booking();
        booking.setId(200L);
        booking.setUser(user);
        booking.setEvent(event);
        booking.setStatus(BookingStatus.CONFIRMED);

        when(bookingRepository.findByIdAndUserId(
                200L,
                101L
        )).thenReturn(Optional.of(booking));

        when(bookingRepository.findByIdAndUserIdWithLock(200L, 101L))
        .thenReturn(Optional.of(booking));

        // Z99 does not exist in our A-J, 1-50 seat layout
        BookingUpdateRequest request = new BookingUpdateRequest();
        request.setQuantity(1);
        request.setSelectedSeats(
                List.of("Z99")
        );

        assertThrows(
                BookingException.class,
                () -> bookingService.updateBooking(200L, request)
        );

        verify(bookingRepository, never())
                .save(any(Booking.class));
    }


    @Test
    void updateBooking_shouldThrowException_whenSeatIsAlreadyBooked() {

        // Create authenticated user
        Jwt jwt = Jwt.withTokenValue("fake-token")
                .header("alg", "none")
                .subject("keycloak-user-123")
                .claim("preferred_username", "testuser")
                .claim("email", "testuser@example.com")
                .build();

        Authentication authentication = mock(Authentication.class);

        when(authentication.getPrincipal())
                .thenReturn(jwt);

        SecurityContextHolder.getContext()
                .setAuthentication(authentication);

        User user = new User();
        user.setId(101L);

        when(userService.getOrCreateUser(
                "keycloak-user-123",
                "testuser",
                "testuser@example.com"
        )).thenReturn(user);

        Event event = new Event();
        event.setId(2L);
        event.setEventDate(
                LocalDateTime.now().plusDays(2)
        );
        event.setAvailableTickets(500); // Give the event enough available tickets

        // Mock the event lookup performed by updateBooking()
        when(eventRepository.findByIdWithLock(2L))
                .thenReturn(Optional.of(event));

        // Current user's booking
        Booking currentBooking = new Booking();
        currentBooking.setId(200L);
        currentBooking.setUser(user);
        currentBooking.setEvent(event);
        currentBooking.setStatus(BookingStatus.CONFIRMED);
        currentBooking.setQuantity(2);
        currentBooking.setSelectedSeats(
                List.of("A1", "A2")
        );

        

        when(bookingRepository.findByIdAndUserId(
                200L,
                101L
        )).thenReturn(Optional.of(currentBooking));

        when(bookingRepository.findByIdAndUserIdWithLock(200L, 101L))
        .thenReturn(Optional.of(currentBooking));

        

        // Simulate SeatService rejecting A3 because another booking owns it
doThrow(new BookingException("Seat is already booked: A3"))
        .when(seatService)
        .updateSeats(
                eq(currentBooking),
                eq(List.of("A1", "A2", "A3"))
        );

        // User attempts to add already-booked A3
        BookingUpdateRequest request = new BookingUpdateRequest();
        request.setQuantity(3);
        request.setSelectedSeats(
                List.of("A1", "A2", "A3")
        );

        assertThrows(
                BookingException.class,
                () -> bookingService.updateBooking(200L, request)
        );

        // Update must not be saved
        verify(bookingRepository, never())
                .save(any(Booking.class));
    }


    // =========================================================
    // CLEAN UP SECURITY CONTEXT AFTER EVERY TEST
    // =========================================================

    @AfterEach
    void clearSecurityContext() {

        // Remove the fake authentication after every test
        SecurityContextHolder.clearContext();
    }
}
