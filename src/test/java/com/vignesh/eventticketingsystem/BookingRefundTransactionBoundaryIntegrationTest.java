package com.vignesh.eventticketingsystem;

import com.razorpay.RazorpayClient;
import com.vignesh.eventticketingsystem.dto.RefundRequest;
import com.vignesh.eventticketingsystem.dto.RazorpayRefundResult;
import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.entity.Payment;
import com.vignesh.eventticketingsystem.entity.PaymentStatus;
import com.vignesh.eventticketingsystem.entity.RefundStatus;
import com.vignesh.eventticketingsystem.entity.Seat;
import com.vignesh.eventticketingsystem.entity.SeatStatus;
import com.vignesh.eventticketingsystem.entity.User;
import com.vignesh.eventticketingsystem.repository.BookingRepository;
import com.vignesh.eventticketingsystem.repository.EventRepository;
import com.vignesh.eventticketingsystem.repository.PaymentRepository;
import com.vignesh.eventticketingsystem.repository.SeatRepository;
import com.vignesh.eventticketingsystem.repository.UserRepository;
import com.vignesh.eventticketingsystem.service.BookingService;
import com.vignesh.eventticketingsystem.service.RazorpayRefundClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Import(IntegrationTestConfiguration.class)
class BookingRefundTransactionBoundaryIntegrationTest {

    @Autowired
    private BookingService bookingService;
    @Autowired
    private BookingRepository bookingRepository;
    @Autowired
    private EventRepository eventRepository;
    @Autowired
    private PaymentRepository paymentRepository;
    @Autowired
    private SeatRepository seatRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private RazorpayRefundClient razorpayRefundClient;
    @MockitoBean(name = "razorpayClient")
    private RazorpayClient razorpayClient;

    private TransactionTemplate transactionTemplate;
    private Long userId;
    private Long eventId;
    private Long bookingId;
    private String keycloakId;

    @BeforeEach
    void setUpTransactionTemplate() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        transactionTemplate.executeWithoutResult(status -> {
            if (bookingId != null) {
                seatRepository.deleteAll(seatRepository.findByBookingId(bookingId));
                paymentRepository.findByBookingId(bookingId)
                        .ifPresent(paymentRepository::delete);
                bookingRepository.findById(bookingId)
                        .ifPresent(bookingRepository::delete);
            }
            if (eventId != null) {
                eventRepository.findById(eventId).ifPresent(eventRepository::delete);
            }
            if (userId != null) {
                userRepository.findById(userId).ifPresent(userRepository::delete);
            }
        });
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void cancelBooking_shouldCommitPreparationBeforeProviderCallAndFinalizeAfterward() {
        keycloakId = "refund-boundary-" + UUID.randomUUID();
        transactionTemplate.executeWithoutResult(status -> {
            User user = new User();
            user.setKeycloakId(keycloakId);
            user.setName("Refund Boundary User");
            user.setEmail(keycloakId + "@example.test");
            user.setPassword("unused");
            user.setRole("USER");
            userId = userRepository.save(user).getId();

            Event event = new Event();
            event.setTitle("Refund transaction boundary test");
            event.setTotalTickets(5);
            event.setAvailableTickets(4);
            eventId = eventRepository.save(event).getId();

            Booking booking = new Booking();
            booking.setUser(user);
            booking.setEvent(event);
            booking.setQuantity(1);
            booking.setStatus(BookingStatus.CONFIRMED);
            bookingId = bookingRepository.save(booking).getId();

            Payment payment = new Payment();
            payment.setBooking(booking);
            payment.setAmount(new BigDecimal("25.00"));
            payment.setStatus(PaymentStatus.SUCCESS);
            payment.setProviderPaymentId("pay_boundary_test");
            paymentRepository.save(payment);

            Seat seat = new Seat();
            seat.setEvent(event);
            seat.setBooking(booking);
            seat.setSeatNumber("A1");
            seat.setStatus(SeatStatus.BOOKED);
            seatRepository.save(seat);
        });

        Jwt jwt = Jwt.withTokenValue("refund-boundary-token")
                .header("alg", "none")
                .subject(keycloakId)
                .claim("preferred_username", "refund-boundary-user")
                .claim("email", keycloakId + "@example.test")
                .build();
        SecurityContextHolder.getContext()
                .setAuthentication(new JwtAuthenticationToken(jwt));

        AtomicBoolean providerSawNoTransaction = new AtomicBoolean();
        when(razorpayRefundClient.createRefund(any(RefundRequest.class)))
                .thenAnswer(invocation -> {
                    assertFalse(TransactionSynchronizationManager
                            .isActualTransactionActive());
                    providerSawNoTransaction.set(true);

                    RefundRequest request = invocation.getArgument(0);
                    transactionTemplate.executeWithoutResult(status -> {
                        Booking preparedBooking = bookingRepository.findById(bookingId)
                                .orElseThrow();
                        Payment preparedPayment = paymentRepository
                                .findByBookingId(bookingId)
                                .orElseThrow();

                        assertEquals(
                                BookingStatus.CANCELLATION_PENDING,
                                preparedBooking.getStatus());
                        assertEquals(PaymentStatus.SUCCESS, preparedPayment.getStatus());
                        assertEquals(RefundStatus.PENDING, preparedPayment.getRefundStatus());
                        assertNull(preparedPayment.getProviderRefundId());
                        assertNotNull(preparedPayment.getRefundIdempotencyKey());
                        assertEquals(
                                preparedPayment.getRefundIdempotencyKey(),
                                request.refundIdempotencyKey());
                        assertEquals("pay_boundary_test", request.providerPaymentId());
                        assertEquals(new BigDecimal("25.00"), request.amount());
                    });

                    return new RazorpayRefundResult(
                            "rfnd_boundary_test", RefundStatus.PENDING);
                });

        bookingService.cancelBooking(bookingId);

        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        assertTrue(providerSawNoTransaction.get());
        verify(razorpayRefundClient, times(1))
                .createRefund(any(RefundRequest.class));

        transactionTemplate.executeWithoutResult(status -> {
            Booking finalizedBooking = bookingRepository.findById(bookingId)
                    .orElseThrow();
            Event persistedEvent = eventRepository.findById(eventId).orElseThrow();
            Payment finalizedPayment = paymentRepository.findByBookingId(bookingId)
                    .orElseThrow();
            Seat persistedSeat = seatRepository.findByBookingId(bookingId)
                    .stream()
                    .findFirst()
                    .orElseThrow();

            assertEquals(BookingStatus.CANCELLATION_PENDING, finalizedBooking.getStatus());
            assertEquals(4, persistedEvent.getAvailableTickets());
            assertEquals(PaymentStatus.SUCCESS, finalizedPayment.getStatus());
            assertEquals(RefundStatus.PENDING, finalizedPayment.getRefundStatus());
            assertEquals("rfnd_boundary_test", finalizedPayment.getProviderRefundId());
            assertEquals(SeatStatus.BOOKED, persistedSeat.getStatus());
            assertEquals(bookingId, persistedSeat.getBooking().getId());
        });
    }
}
