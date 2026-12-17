package com.vignesh.eventticketingsystem;

import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.repository.BookingRepository;
import com.vignesh.eventticketingsystem.repository.EventRepository;
import com.vignesh.eventticketingsystem.repository.PaymentRepository;
import com.vignesh.eventticketingsystem.repository.SeatRepository;
import com.vignesh.eventticketingsystem.service.BookingService;
import com.vignesh.eventticketingsystem.service.RazorpayRefundClient;
import com.vignesh.eventticketingsystem.entity.Seat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import com.vignesh.eventticketingsystem.dto.BookingCreateRequest;
import com.vignesh.eventticketingsystem.dto.PaymentOrderResponse;
import com.vignesh.eventticketingsystem.dto.PaymentVerificationRequest;
import com.vignesh.eventticketingsystem.dto.RazorpayRefundResult;
import com.vignesh.eventticketingsystem.dto.RefundRequest;
import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import com.vignesh.eventticketingsystem.entity.Payment;
import com.vignesh.eventticketingsystem.entity.PaymentStatus;
import com.vignesh.eventticketingsystem.entity.RefundStatus;
import com.vignesh.eventticketingsystem.entity.SeatStatus;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Import(IntegrationTestConfiguration.class)
@Transactional
class BookingIntegrationTest {

    @MockitoBean(name = "razorpayClient")
    private RazorpayClient razorpayClient;

    @MockitoBean
    private RazorpayRefundClient razorpayRefundClient;

    @BeforeEach
    void stubRazorpayOrderCreation() throws RazorpayException {
        IntegrationTestConfiguration.stubRazorpayOrderCreation(razorpayClient);
    }

    @Autowired
    private BookingService bookingService;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Value("${razorpay.key.secret}")
    private String razorpayKeySecret;

    @Test
    void shouldSaveAndRetrieveEvent() {

        // Create an event
        Event event = new Event();
        event.setTitle("Integration Test Event");
        event.setDescription("Testing PostgreSQL integration");
        event.setLocation("Chennai");
        event.setTotalTickets(100);
        event.setAvailableTickets(100);

        // Save the event to the real database
        Event savedEvent = eventRepository.save(event);

        // Retrieve the event from the real database
        Event foundEvent = eventRepository.findById(savedEvent.getId())
                .orElseThrow();

        // Verify that PostgreSQL stored the event correctly
        assertEquals("Integration Test Event", foundEvent.getTitle());
        assertEquals(100, foundEvent.getTotalTickets());
        assertEquals(100, foundEvent.getAvailableTickets());
    }
    @Test
void shouldCreateBookingWithRealDatabase() {

    // Create an event with 100 available tickets
    Event event = new Event();
    event.setTitle("Integration Booking Event");
    event.setDescription("Testing real booking flow");
    event.setLocation("Chennai");
    event.setEventDate(java.time.LocalDateTime.now().plusDays(10));
    event.setTotalTickets(100);
    event.setAvailableTickets(100);
    event.setTicketPrice(new BigDecimal("500"));

    Event savedEvent = eventRepository.save(event);

    // Create the seats required by this booking
    Seat seat1 = new Seat();
    seat1.setEvent(savedEvent);
    seat1.setSeatNumber("A1");
    seat1.setStatus(SeatStatus.AVAILABLE);

    Seat seat2 = new Seat();
    seat2.setEvent(savedEvent);
    seat2.setSeatNumber("A2");
    seat2.setStatus(SeatStatus.AVAILABLE);

    seatRepository.saveAll(List.of(seat1, seat2));

    // Create fake Keycloak authentication
    Jwt jwt = Jwt.withTokenValue("integration-test-token")
            .header("alg", "none")
            .subject("integration-user-123")
            .claim("preferred_username", "integrationuser")
            .claim("email", "integration@example.com")
            .build();

    Authentication authentication =
            new JwtAuthenticationToken(jwt);

    SecurityContextHolder.getContext()
            .setAuthentication(authentication);

    // Create a booking request for two seats
    BookingCreateRequest request = new BookingCreateRequest();
    request.setEventId(savedEvent.getId());
    request.setQuantity(2);
    request.setSelectedSeats(List.of("A1", "A2"));

    // Execute the real booking service
    var response = bookingService.createBooking(request);

    // Verify the booking response
    assertEquals(2, response.getQuantity());
    assertEquals(BookingStatus.PENDING_PAYMENT, response.getStatus());
    assertEquals(List.of("A1", "A2"), response.getSelectedSeats());

    // Reload the event from PostgreSQL
    Event updatedEvent = eventRepository.findById(savedEvent.getId())
            .orElseThrow();

    // Two tickets should now be reserved
    assertEquals(98, updatedEvent.getAvailableTickets());

    // Verify the booking was actually stored
    Booking booking = bookingRepository.findById(response.getId())
            .orElseThrow();

    assertEquals(BookingStatus.PENDING_PAYMENT, booking.getStatus());
    assertEquals(2, booking.getQuantity());

    // Verify both seats are now held
    List<com.vignesh.eventticketingsystem.entity.Seat> heldSeats =
            seatRepository.findByBookingId(booking.getId());

    assertEquals(2, heldSeats.size());

    assertEquals(SeatStatus.HELD, heldSeats.get(0).getStatus());
    assertEquals(SeatStatus.HELD, heldSeats.get(1).getStatus());

    // Verify payment was created
    Payment payment = paymentRepository
            .findByBookingId(booking.getId())
            .orElseThrow();

    assertEquals(PaymentStatus.CREATED, payment.getStatus());
    assertEquals(new BigDecimal("1000"), payment.getAmount());
}
@Test
void shouldConfirmPaymentWithRealDatabase() throws Exception {

    // Create an event with available tickets
    Event event = new Event();
    event.setTitle("Payment Integration Event");
    event.setDescription("Testing payment confirmation");
    event.setLocation("Chennai");
    event.setEventDate(java.time.LocalDateTime.now().plusDays(10));
    event.setTotalTickets(100);
    event.setAvailableTickets(100);
    event.setTicketPrice(new BigDecimal("500"));

    Event savedEvent = eventRepository.save(event);

    // Create two available seats
    Seat seat1 = new Seat();
    seat1.setEvent(savedEvent);
    seat1.setSeatNumber("A1");
    seat1.setStatus(SeatStatus.AVAILABLE);

    Seat seat2 = new Seat();
    seat2.setEvent(savedEvent);
    seat2.setSeatNumber("A2");
    seat2.setStatus(SeatStatus.AVAILABLE);

    seatRepository.saveAll(List.of(seat1, seat2));

    // Create fake authenticated user
    Jwt jwt = Jwt.withTokenValue("integration-test-token")
            .header("alg", "none")
            .subject("integration-user-123")
            .claim("preferred_username", "integrationuser")
            .claim("email", "integration@example.com")
            .build();

    Authentication authentication =
            new JwtAuthenticationToken(jwt);

    SecurityContextHolder.getContext()
            .setAuthentication(authentication);

    // Create the booking first
    BookingCreateRequest request = new BookingCreateRequest();
    request.setEventId(savedEvent.getId());
    request.setQuantity(2);
    request.setSelectedSeats(List.of("A1", "A2"));

    var bookingResponse = bookingService.createBooking(request);

    // Confirm the payment
    PaymentVerificationRequest verificationRequest =
            createVerifiedPaymentRequest(
                    bookingResponse.getPayment(),
                    "pay_integration_confirm"
            );
    var confirmedResponse = bookingService.confirmPayment(
            bookingResponse.getId(),
            verificationRequest
    );

    // Verify booking is confirmed
    assertEquals(
            BookingStatus.CONFIRMED,
            confirmedResponse.getStatus()
    );

    // Read the booking from PostgreSQL
    Booking booking = bookingRepository
            .findById(bookingResponse.getId())
            .orElseThrow();

    assertEquals(
            BookingStatus.CONFIRMED,
            booking.getStatus()
    );

    // Verify payment became successful
    Payment payment = paymentRepository
            .findByBookingId(booking.getId())
            .orElseThrow();

    assertEquals(
            PaymentStatus.SUCCESS,
            payment.getStatus()
    );

    // Verify seats became BOOKED
    List<Seat> bookedSeats =
            seatRepository.findByBookingId(booking.getId());

    assertEquals(2, bookedSeats.size());

    assertEquals(SeatStatus.BOOKED, bookedSeats.get(0).getStatus());
    assertEquals(SeatStatus.BOOKED, bookedSeats.get(1).getStatus());
}
@Test
void shouldPrepareBookingCancellationWithoutReleasingSeats() throws Exception {

    when(razorpayRefundClient.createRefund(any(RefundRequest.class)))
            .thenReturn(new RazorpayRefundResult(
                    "rfnd_integration_pending", RefundStatus.PENDING));

    Event event = new Event();
    event.setTitle("Cancellation Integration Event");
    event.setDescription("Testing booking cancellation");
    event.setLocation("Chennai");
    event.setEventDate(java.time.LocalDateTime.now().plusDays(10));
    event.setTotalTickets(100);
    event.setAvailableTickets(100);
    event.setTicketPrice(new BigDecimal("500"));

    Event savedEvent = eventRepository.save(event);

    // Create two available seats
    Seat seat1 = new Seat();
    seat1.setEvent(savedEvent);
    seat1.setSeatNumber("A1");
    seat1.setStatus(SeatStatus.AVAILABLE);

    Seat seat2 = new Seat();
    seat2.setEvent(savedEvent);
    seat2.setSeatNumber("A2");
    seat2.setStatus(SeatStatus.AVAILABLE);

    seatRepository.saveAll(List.of(seat1, seat2));

    // Create authenticated test user
    Jwt jwt = Jwt.withTokenValue("integration-test-token")
            .header("alg", "none")
            .subject("integration-user-123")
            .claim("preferred_username", "integrationuser")
            .claim("email", "integration@example.com")
            .build();

    Authentication authentication =
            new JwtAuthenticationToken(jwt);

    SecurityContextHolder.getContext()
            .setAuthentication(authentication);

    // Create a booking for A1 and A2
    BookingCreateRequest request = new BookingCreateRequest();
    request.setEventId(savedEvent.getId());
    request.setQuantity(2);
    request.setSelectedSeats(List.of("A1", "A2"));

    var bookingResponse = bookingService.createBooking(request);

    // Confirm payment with a valid Razorpay-style signature
    PaymentVerificationRequest verificationRequest =
            createVerifiedPaymentRequest(
                    bookingResponse.getPayment(),
                    "pay_integration_cancel"
            );
    bookingService.confirmPayment(
            bookingResponse.getId(),
            verificationRequest
    );

    // Cancel the booking
bookingService.cancelBooking(bookingResponse.getId());

// Verify cancellation preparation was persisted
Booking pendingCancellation = bookingRepository
        .findById(bookingResponse.getId())
        .orElseThrow();

assertEquals(
        BookingStatus.CANCELLATION_PENDING,
        pendingCancellation.getStatus()
);

// Verify event inventory remains reserved
Event updatedEvent = eventRepository
        .findById(savedEvent.getId())
        .orElseThrow();

assertEquals(98, updatedEvent.getAvailableTickets());

// Verify refund preparation did not mark the payment as refunded
Payment payment = paymentRepository
        .findByBookingId(bookingResponse.getId())
        .orElseThrow();

assertEquals(PaymentStatus.SUCCESS, payment.getStatus());
assertEquals(RefundStatus.PENDING, payment.getRefundStatus());
assertEquals("rfnd_integration_pending", payment.getProviderRefundId());
assertEquals(36, payment.getRefundIdempotencyKey().length());

// Verify A1 and A2 remain booked
Seat retainedSeat1 = seatRepository
        .findByEventIdAndSeatNumber(savedEvent.getId(), "A1")
        .orElseThrow();

Seat retainedSeat2 = seatRepository
        .findByEventIdAndSeatNumber(savedEvent.getId(), "A2")
        .orElseThrow();

assertEquals(SeatStatus.BOOKED, retainedSeat1.getStatus());
assertEquals(bookingResponse.getId(), retainedSeat1.getBooking().getId());

assertEquals(SeatStatus.BOOKED, retainedSeat2.getStatus());
assertEquals(bookingResponse.getId(), retainedSeat2.getBooking().getId());
}

@Test
void shouldExpirePendingBookingWithRealDatabase() {

    Event event = new Event();
    event.setTitle("Expiry Integration Event");
    event.setDescription("Testing booking expiry");
    event.setLocation("Chennai");
    event.setEventDate(java.time.LocalDateTime.now().plusDays(10));
    event.setTotalTickets(100);
    event.setAvailableTickets(100);
    event.setTicketPrice(new BigDecimal("500"));

    Event savedEvent = eventRepository.save(event);

    // Create two available seats
    Seat seat1 = new Seat();
    seat1.setEvent(savedEvent);
    seat1.setSeatNumber("A1");
    seat1.setStatus(SeatStatus.AVAILABLE);

    Seat seat2 = new Seat();
    seat2.setEvent(savedEvent);
    seat2.setSeatNumber("A2");
    seat2.setStatus(SeatStatus.AVAILABLE);

    seatRepository.saveAll(List.of(seat1, seat2));

    // Create authenticated test user
    Jwt jwt = Jwt.withTokenValue("integration-test-token")
            .header("alg", "none")
            .subject("integration-user-123")
            .claim("preferred_username", "integrationuser")
            .claim("email", "integration@example.com")
            .build();

    Authentication authentication =
            new JwtAuthenticationToken(jwt);

    SecurityContextHolder.getContext()
            .setAuthentication(authentication);

    // Create a pending booking
    BookingCreateRequest request = new BookingCreateRequest();
    request.setEventId(savedEvent.getId());
    request.setQuantity(2);
    request.setSelectedSeats(List.of("A1", "A2"));

    var bookingResponse = bookingService.createBooking(request);

    // Get the actual booking from the database
    Booking booking = bookingRepository
            .findById(bookingResponse.getId())
            .orElseThrow();

    // Make the payment window already expired
    booking.setExpiresAt(
            java.time.LocalDateTime.now().minusMinutes(1)
    );

    bookingRepository.save(booking);

    // Run the expiry process
    bookingService.expirePendingBookings();

    // Verify booking was cancelled
    Booking expiredBooking = bookingRepository
            .findById(booking.getId())
            .orElseThrow();

    assertEquals(
            BookingStatus.CANCELLED,
            expiredBooking.getStatus()
    );

    // Verify event inventory was restored
    Event updatedEvent = eventRepository
            .findById(savedEvent.getId())
            .orElseThrow();

    assertEquals(
            100,
            updatedEvent.getAvailableTickets()
    );

    // Verify payment was failed
    Payment payment = paymentRepository
            .findByBookingId(booking.getId())
            .orElseThrow();

    assertEquals(
            PaymentStatus.FAILED,
            payment.getStatus()
    );

    // Verify A1 was released
    Seat updatedSeat1 = seatRepository
            .findByEventIdAndSeatNumber(
                    savedEvent.getId(),
                    "A1"
            )
            .orElseThrow();

    assertEquals(
            SeatStatus.AVAILABLE,
            updatedSeat1.getStatus()
    );

    assertEquals(null, updatedSeat1.getBooking());

    // Verify A2 was released
    Seat updatedSeat2 = seatRepository
            .findByEventIdAndSeatNumber(
                    savedEvent.getId(),
                    "A2"
            )
            .orElseThrow();

    assertEquals(
            SeatStatus.AVAILABLE,
            updatedSeat2.getStatus()
    );

    assertEquals(null, updatedSeat2.getBooking());
}

    private PaymentVerificationRequest createVerifiedPaymentRequest(
            PaymentOrderResponse paymentOrder,
            String paymentId) throws Exception {

        String signaturePayload =
                paymentOrder.getOrderId() + "|" + paymentId;
        Mac hmac = Mac.getInstance("HmacSHA256");
        hmac.init(new SecretKeySpec(
                razorpayKeySecret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
        ));

        PaymentVerificationRequest request =
                new PaymentVerificationRequest();
        request.setRazorpayOrderId(paymentOrder.getOrderId());
        request.setRazorpayPaymentId(paymentId);
        request.setRazorpaySignature(HexFormat.of().formatHex(
                hmac.doFinal(signaturePayload.getBytes(StandardCharsets.UTF_8))
        ));
        return request;
    }

    @AfterEach
    void clearSecurityContext() {

        // Remove the fake authentication after each integration test
        SecurityContextHolder.clearContext();
    }
}
