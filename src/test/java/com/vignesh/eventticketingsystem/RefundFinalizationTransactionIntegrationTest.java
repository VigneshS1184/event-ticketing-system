package com.vignesh.eventticketingsystem;

import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.entity.Payment;
import com.vignesh.eventticketingsystem.entity.PaymentStatus;
import com.vignesh.eventticketingsystem.entity.RefundStatus;
import com.vignesh.eventticketingsystem.entity.Seat;
import com.vignesh.eventticketingsystem.entity.SeatStatus;
import com.vignesh.eventticketingsystem.exception.BookingException;
import com.vignesh.eventticketingsystem.repository.BookingRepository;
import com.vignesh.eventticketingsystem.repository.EventRepository;
import com.vignesh.eventticketingsystem.repository.PaymentRepository;
import com.vignesh.eventticketingsystem.repository.SeatRepository;
import com.vignesh.eventticketingsystem.service.RefundFinalizationService;
import com.vignesh.eventticketingsystem.service.SeatService;
import com.razorpay.RazorpayClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest
@ActiveProfiles("test")
@org.springframework.context.annotation.Import(IntegrationTestConfiguration.class)
class RefundFinalizationTransactionIntegrationTest {

    @Autowired
    private RefundFinalizationService finalizationService;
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
    private SeatService seatService;
    @MockitoBean(name = "razorpayClient")
    private RazorpayClient razorpayClient;

    private Long bookingId;
    private Long eventId;
    private Long seatId;
    private TransactionTemplate transactionTemplate;

    @org.junit.jupiter.api.BeforeEach
    void setUpTransactionTemplate() {
        transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @AfterEach
    void cleanUp() {
        transactionTemplate.executeWithoutResult(status -> {
            if (bookingId != null) {
                List<Seat> seats = seatRepository.findByBookingId(bookingId);
                seatRepository.deleteAll(seats);
                if (seatId != null) {
                    seatRepository.findById(seatId).ifPresent(seatRepository::delete);
                }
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
    void finalizationFailureShouldRollBackAllDatabaseChanges() {
        Event event = new Event();
        event.setTitle("Refund rollback test");
        event.setTotalTickets(5);
        event.setAvailableTickets(4);
        Event savedEvent = eventRepository.save(event);
        eventId = savedEvent.getId();

        Booking booking = new Booking();
        booking.setEvent(savedEvent);
        booking.setQuantity(1);
        booking.setStatus(BookingStatus.CANCELLATION_PENDING);
        Booking savedBooking = bookingRepository.save(booking);
        bookingId = savedBooking.getId();

        Payment payment = new Payment();
        payment.setBooking(savedBooking);
        payment.setAmount(new BigDecimal("10.00"));
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setRefundStatus(RefundStatus.PENDING);
        paymentRepository.save(payment);

        Seat seat = new Seat();
        seat.setEvent(savedEvent);
        seat.setBooking(savedBooking);
        seat.setSeatNumber("A1");
        seat.setStatus(SeatStatus.BOOKED);
        seatRepository.save(seat);

        doAnswer(invocation -> {
            List<Seat> assignedSeats = seatRepository.findByBookingId(bookingId);
            assignedSeats.forEach(assignedSeat -> {
                assignedSeat.setStatus(SeatStatus.AVAILABLE);
                assignedSeat.setBooking(null);
            });
            seatRepository.saveAll(assignedSeats);
            throw new BookingException("Simulated failure after seat writes");
        }).when(seatService).releaseSeats(any(Booking.class));

        assertThrows(
                BookingException.class,
                () -> finalizationService.finalizeRefund(
                        bookingId, RefundStatus.PROCESSED, "rfnd_rollback"));

        transactionTemplate.executeWithoutResult(status -> {
            Booking persistedBooking = bookingRepository.findById(bookingId)
                    .orElseThrow();
            Event persistedEvent = eventRepository.findById(eventId)
                    .orElseThrow();
            Payment persistedPayment = paymentRepository.findByBookingId(bookingId)
                    .orElseThrow();
            Seat persistedSeat = seatRepository.findByBookingId(bookingId)
                    .stream()
                    .findFirst()
                    .orElseThrow();

            assertEquals(
                    BookingStatus.CANCELLATION_PENDING,
                    persistedBooking.getStatus());
            assertEquals(4, persistedEvent.getAvailableTickets());
            assertEquals(PaymentStatus.SUCCESS, persistedPayment.getStatus());
            assertEquals(RefundStatus.PENDING, persistedPayment.getRefundStatus());
            assertNull(persistedPayment.getProviderRefundId());
            assertEquals(SeatStatus.BOOKED, persistedSeat.getStatus());
            assertEquals(bookingId, persistedSeat.getBooking().getId());
        });
    }

    @Test
    void simultaneousProcessedFinalizationsShouldFinalizeOnlyOnce() throws Exception {
        transactionTemplate.executeWithoutResult(status -> {
            Event event = new Event();
            event.setTitle("Concurrent refund finalization test");
            event.setTotalTickets(5);
            event.setAvailableTickets(4);
            Event savedEvent = eventRepository.save(event);
            eventId = savedEvent.getId();

            Booking booking = new Booking();
            booking.setEvent(savedEvent);
            booking.setQuantity(1);
            booking.setStatus(BookingStatus.CANCELLATION_PENDING);
            Booking savedBooking = bookingRepository.save(booking);
            bookingId = savedBooking.getId();

            Payment payment = new Payment();
            payment.setBooking(savedBooking);
            payment.setAmount(new BigDecimal("10.00"));
            payment.setStatus(PaymentStatus.SUCCESS);
            payment.setRefundStatus(RefundStatus.PENDING);
            paymentRepository.save(payment);

            Seat seat = new Seat();
            seat.setEvent(savedEvent);
            seat.setBooking(savedBooking);
            seat.setSeatNumber("A1");
            seat.setStatus(SeatStatus.HELD);
            seatId = seatRepository.save(seat).getId();
        });

        AtomicInteger releaseCount = new AtomicInteger();
        doAnswer(invocation -> {
            releaseCount.incrementAndGet();
            List<Seat> assignedSeats = seatRepository.findByBookingId(bookingId);
            assignedSeats.forEach(assignedSeat -> {
                assignedSeat.setStatus(SeatStatus.AVAILABLE);
                assignedSeat.setBooking(null);
            });
            seatRepository.saveAll(assignedSeats);
            return null;
        }).when(seatService).releaseSeats(any());

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Throwable> first = executor.submit(() -> finalizeAfterStart(
                    ready, start, bookingId));
            Future<Throwable> second = executor.submit(() -> finalizeAfterStart(
                    ready, start, bookingId));

            assertTrue(ready.await(10, TimeUnit.SECONDS),
                    "Both finalization workers should be ready before release");
            start.countDown();

            Throwable firstFailure = first.get(20, TimeUnit.SECONDS);
            Throwable secondFailure = second.get(20, TimeUnit.SECONDS);
            assertNull(firstFailure, "First finalization should complete safely");
            assertNull(secondFailure, "Duplicate finalization should complete safely");
        } finally {
            start.countDown();
            executor.shutdown();
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
                assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS),
                        "Finalization workers should terminate");
            }
        }

        transactionTemplate.executeWithoutResult(status -> {
            Booking persistedBooking = bookingRepository.findById(bookingId)
                    .orElseThrow();
            Event persistedEvent = eventRepository.findById(eventId)
                    .orElseThrow();
            Payment persistedPayment = paymentRepository.findByBookingId(bookingId)
                    .orElseThrow();
            Seat persistedSeat = seatRepository.findById(seatId).orElseThrow();

            assertEquals(BookingStatus.CANCELLED, persistedBooking.getStatus());
            assertEquals(PaymentStatus.REFUNDED, persistedPayment.getStatus());
            assertEquals(RefundStatus.PROCESSED, persistedPayment.getRefundStatus());
            assertEquals("rfnd_concurrent", persistedPayment.getProviderRefundId());
            assertEquals(5, persistedEvent.getAvailableTickets());
            assertEquals(SeatStatus.AVAILABLE, persistedSeat.getStatus());
            assertNull(persistedSeat.getBooking());
        });
        assertEquals(1, releaseCount.get(),
                "The seat release should run only for the first finalization");
    }

    private Throwable finalizeAfterStart(
            CountDownLatch ready,
            CountDownLatch start,
            Long id) {
        ready.countDown();
        try {
            if (!start.await(10, TimeUnit.SECONDS)) {
                return new AssertionError("Timed out waiting to start finalization");
            }
            finalizationService.finalizeRefund(
                    id, RefundStatus.PROCESSED, "rfnd_concurrent");
            return null;
        } catch (Throwable failure) {
            return failure;
        }
    }
}
