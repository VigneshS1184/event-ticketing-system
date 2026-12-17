package com.vignesh.eventticketingsystem;

import com.razorpay.RazorpayClient;
import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.entity.Payment;
import com.vignesh.eventticketingsystem.entity.PaymentStatus;
import com.vignesh.eventticketingsystem.entity.Seat;
import com.vignesh.eventticketingsystem.entity.SeatStatus;
import com.vignesh.eventticketingsystem.exception.BookingException;
import com.vignesh.eventticketingsystem.repository.BookingRepository;
import com.vignesh.eventticketingsystem.repository.EventRepository;
import com.vignesh.eventticketingsystem.repository.PaymentRepository;
import com.vignesh.eventticketingsystem.repository.SeatRepository;
import com.vignesh.eventticketingsystem.service.BookingService;
import com.vignesh.eventticketingsystem.service.BookingScheduler;
import com.vignesh.eventticketingsystem.service.PaymentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest
@ActiveProfiles("test")
@org.springframework.context.annotation.Import(IntegrationTestConfiguration.class)
class BookingExpirationTransactionIntegrationTest {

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
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private PaymentService paymentService;
    @MockitoBean
    private BookingScheduler bookingScheduler;
    @MockitoBean(name = "razorpayClient")
    private RazorpayClient razorpayClient;

    private TransactionTemplate transactionTemplate;
    private Long eventId;
    private Long failingBookingId;
    private final List<Long> bookingIds = new ArrayList<>();
    private final List<Long> seatIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @AfterEach
    void cleanUp() {
        transactionTemplate.executeWithoutResult(status -> {
            for (Long seatId : seatIds) {
                seatRepository.findById(seatId).ifPresent(seatRepository::delete);
            }
            for (Long bookingId : bookingIds) {
                paymentRepository.findByBookingId(bookingId)
                        .ifPresent(paymentRepository::delete);
                bookingRepository.findById(bookingId)
                        .ifPresent(bookingRepository::delete);
            }
            if (eventId != null) {
                eventRepository.findById(eventId).ifPresent(eventRepository::delete);
            }
        });
    }

    @Test
    void expirationCandidatesUseSeparateTransactionsAndFailureDoesNotUndoPriorWork() {
        transactionTemplate.executeWithoutResult(status -> {
            Event event = new Event();
            event.setTitle("Expiration transaction isolation test");
            event.setTotalTickets(5);
            event.setAvailableTickets(3);
            Event savedEvent = eventRepository.save(event);
            eventId = savedEvent.getId();

            for (int index = 0; index < 2; index++) {
                Booking booking = new Booking();
                booking.setEvent(savedEvent);
                booking.setQuantity(1);
                booking.setStatus(BookingStatus.PENDING_PAYMENT);
                booking.setExpiresAt(LocalDateTime.now().minusMinutes(1));
                Booking savedBooking = bookingRepository.save(booking);
                bookingIds.add(savedBooking.getId());

                Payment payment = new Payment();
                payment.setBooking(savedBooking);
                payment.setAmount(new BigDecimal("10.00"));
                payment.setStatus(PaymentStatus.CREATED);
                paymentRepository.save(payment);

                Seat seat = new Seat();
                seat.setEvent(savedEvent);
                seat.setBooking(savedBooking);
                seat.setSeatNumber("A" + (index + 1));
                seat.setStatus(SeatStatus.HELD);
                seatIds.add(seatRepository.save(seat).getId());
            }
        });

        bookingIds.sort(Long::compareTo);
        failingBookingId = bookingIds.get(1);
        List<Integer> transactionCompletions =
                Collections.synchronizedList(new ArrayList<>());

        doAnswer(invocation -> {
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive(),
                    "Payment failure handling must run inside candidate transaction");
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCompletion(int status) {
                            transactionCompletions.add(status);
                        }
                    });

            Long bookingId = invocation.getArgument(0);
            Payment payment = paymentRepository.findByBookingId(bookingId)
                    .orElseThrow();
            payment.setStatus(PaymentStatus.FAILED);
            paymentRepository.save(payment);
            if (bookingId.equals(failingBookingId)) {
                throw new BookingException("Simulated failure for one candidate");
            }
            return payment;
        }).when(paymentService).failPayment(anyLong());

        assertThrows(BookingException.class, bookingService::expirePendingBookings);

        assertEquals(List.of(
                        TransactionSynchronization.STATUS_COMMITTED,
                        TransactionSynchronization.STATUS_ROLLED_BACK),
                transactionCompletions,
                "Each candidate should complete in its own transaction");

        transactionTemplate.executeWithoutResult(status -> {
            Event persistedEvent = eventRepository.findById(eventId).orElseThrow();
            assertEquals(4, persistedEvent.getAvailableTickets(),
                    "Only the successful candidate's inventory is restored");

            Booking completed = bookingRepository.findById(bookingIds.get(0))
                    .orElseThrow();
            Payment completedPayment = paymentRepository
                    .findByBookingId(bookingIds.get(0)).orElseThrow();
            Seat completedSeat = seatRepository.findById(seatIds.get(0))
                    .orElseThrow();
            assertEquals(BookingStatus.CANCELLED, completed.getStatus());
            assertEquals(PaymentStatus.FAILED, completedPayment.getStatus());
            assertEquals(SeatStatus.AVAILABLE, completedSeat.getStatus());
            assertNull(completedSeat.getBooking());

            Booking failed = bookingRepository.findById(failingBookingId)
                    .orElseThrow();
            Payment failedPayment = paymentRepository
                    .findByBookingId(failingBookingId).orElseThrow();
            Seat failedSeat = seatRepository.findById(seatIds.get(1))
                    .orElseThrow();
            assertEquals(BookingStatus.PENDING_PAYMENT, failed.getStatus());
            assertEquals(PaymentStatus.CREATED, failedPayment.getStatus());
            assertEquals(SeatStatus.HELD, failedSeat.getStatus());
            assertEquals(failingBookingId, failedSeat.getBooking().getId());
        });
    }
}
