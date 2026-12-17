package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.entity.Payment;
import com.vignesh.eventticketingsystem.entity.PaymentStatus;
import com.vignesh.eventticketingsystem.entity.RefundStatus;
import com.vignesh.eventticketingsystem.entity.Seat;
import com.vignesh.eventticketingsystem.entity.SeatStatus;
import com.vignesh.eventticketingsystem.exception.BookingException;
import com.vignesh.eventticketingsystem.exception.BookingNotFoundException;
import com.vignesh.eventticketingsystem.exception.EventNotFoundException;
import com.vignesh.eventticketingsystem.repository.BookingRepository;
import com.vignesh.eventticketingsystem.repository.EventRepository;
import com.vignesh.eventticketingsystem.repository.PaymentRepository;
import com.vignesh.eventticketingsystem.repository.SeatRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefundFinalizationServiceTest {

    private static final Long BOOKING_ID = 22L;
    private static final Long EVENT_ID = 9L;

    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private EventRepository eventRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private SeatRepository seatRepository;
    @Mock
    private SeatService seatService;
    @Mock
    private EntityManager entityManager;

    private RefundFinalizationService finalizationService;
    private Booking booking;
    private Event event;
    private Payment payment;
    private List<Seat> seats;

    @BeforeEach
    void setUp() {
        finalizationService = new RefundFinalizationService(
                bookingRepository,
                eventRepository,
                paymentRepository,
                seatService);
        ReflectionTestUtils.setField(
                finalizationService, "entityManager", entityManager);

        event = new Event();
        event.setId(EVENT_ID);
        event.setTotalTickets(50);
        event.setAvailableTickets(48);

        booking = new Booking();
        booking.setId(BOOKING_ID);
        booking.setEvent(event);
        booking.setQuantity(2);
        booking.setStatus(BookingStatus.CANCELLATION_PENDING);

        payment = new Payment();
        payment.setBooking(booking);
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setRefundStatus(RefundStatus.PENDING);

        Seat firstSeat = new Seat();
        firstSeat.setStatus(SeatStatus.BOOKED);
        firstSeat.setBooking(booking);
        Seat secondSeat = new Seat();
        secondSeat.setStatus(SeatStatus.BOOKED);
        secondSeat.setBooking(booking);
        seats = List.of(firstSeat, secondSeat);

        when(bookingRepository.findById(BOOKING_ID))
                .thenReturn(Optional.of(booking));
        lenient().when(eventRepository.findByIdWithLock(EVENT_ID))
                .thenReturn(Optional.of(event));
        lenient().when(bookingRepository.findByIdWithLock(BOOKING_ID))
                .thenReturn(Optional.of(booking));
        lenient().when(paymentRepository.findByBookingId(BOOKING_ID))
                .thenReturn(Optional.of(payment));
    }

    @Test
    void finalizeRefund_processedShouldFinalizeAndPersistProviderId() {
        finalizationService.finalizeRefund(
                BOOKING_ID, RefundStatus.PROCESSED, "rfnd_123");

        assertEquals(BookingStatus.CANCELLED, booking.getStatus());
        assertEquals(PaymentStatus.REFUNDED, payment.getStatus());
        assertEquals(RefundStatus.PROCESSED, payment.getRefundStatus());
        assertEquals("rfnd_123", payment.getProviderRefundId());
        verify(seatService).releaseSeats(booking);
        verify(paymentRepository).save(payment);
        verify(bookingRepository).save(booking);
        verify(eventRepository).save(event);
    }

    @Test
    void finalizeRefund_processedShouldRestoreInventoryByBookingQuantity() {
        finalizationService.finalizeRefund(
                BOOKING_ID, RefundStatus.PROCESSED, null);

        assertEquals(50, event.getAvailableTickets());
    }

    @Test
    void finalizeRefund_processedShouldReleaseAllSeatsThroughSeatService() {
        when(seatRepository.findByBookingId(BOOKING_ID)).thenReturn(seats);
        RefundFinalizationService serviceWithRealSeatRelease =
                new RefundFinalizationService(
                        bookingRepository,
                        eventRepository,
                        paymentRepository,
                        new SeatService(seatRepository));
        ReflectionTestUtils.setField(
                serviceWithRealSeatRelease, "entityManager", entityManager);

        serviceWithRealSeatRelease.finalizeRefund(
                BOOKING_ID, RefundStatus.PROCESSED, null);

        verify(seatRepository).findByBookingId(BOOKING_ID);
        verify(seatRepository).saveAll(seats);
        assertTrue(seats.stream().allMatch(seat -> seat.getStatus() == SeatStatus.AVAILABLE));
        assertTrue(seats.stream().allMatch(seat -> seat.getBooking() == null));
    }

    @Test
    void finalizeRefund_repeatedProcessedWithExistingProviderIdShouldNotFinalizeTwice() {
        booking.setStatus(BookingStatus.CANCELLED);
        payment.setStatus(PaymentStatus.REFUNDED);
        payment.setRefundStatus(RefundStatus.PROCESSED);
        payment.setProviderRefundId("rfnd_123");

        finalizationService.finalizeRefund(
                BOOKING_ID, RefundStatus.PROCESSED, "rfnd_123");

        assertEquals(48, event.getAvailableTickets());
        verify(seatService, never()).releaseSeats(booking);
        verify(eventRepository, never()).save(event);
        verify(bookingRepository, never()).save(booking);
        verify(paymentRepository, never()).save(payment);

        InOrder order = inOrder(
                bookingRepository, eventRepository, entityManager, paymentRepository);
        order.verify(bookingRepository).findById(BOOKING_ID);
        order.verify(eventRepository).findByIdWithLock(EVENT_ID);
        order.verify(bookingRepository).findByIdWithLock(BOOKING_ID);
        order.verify(entityManager)
                .refresh(booking, LockModeType.PESSIMISTIC_WRITE);
        order.verify(paymentRepository).findByBookingId(BOOKING_ID);
    }

    @Test
    void finalizeRefund_repeatedProcessedWithMissingStoredIdShouldPersistIncomingId() {
        booking.setStatus(BookingStatus.CANCELLED);
        payment.setStatus(PaymentStatus.REFUNDED);
        payment.setRefundStatus(RefundStatus.PROCESSED);

        finalizationService.finalizeRefund(
                BOOKING_ID, RefundStatus.PROCESSED, "rfnd_backfilled");

        assertEquals("rfnd_backfilled", payment.getProviderRefundId());
        assertEquals(48, event.getAvailableTickets());
        verify(paymentRepository).save(payment);
        verify(seatService, never()).releaseSeats(booking);
        verify(eventRepository, never()).save(event);
        verify(bookingRepository, never()).save(booking);
    }

    @Test
    void finalizeRefund_repeatedProcessedWithBlankIncomingIdShouldPreserveStoredId() {
        booking.setStatus(BookingStatus.CANCELLED);
        payment.setStatus(PaymentStatus.REFUNDED);
        payment.setRefundStatus(RefundStatus.PROCESSED);
        payment.setProviderRefundId("rfnd_original");

        finalizationService.finalizeRefund(
                BOOKING_ID, RefundStatus.PROCESSED, "  ");

        assertEquals("rfnd_original", payment.getProviderRefundId());
        assertEquals(48, event.getAvailableTickets());
        verify(paymentRepository, never()).save(payment);
        verify(seatService, never()).releaseSeats(booking);
        verify(eventRepository, never()).save(event);
        verify(bookingRepository, never()).save(booking);
    }

    @Test
    void finalizeRefund_repeatedProcessedWithConflictingProviderIdShouldBeRejected() {
        booking.setStatus(BookingStatus.CANCELLED);
        payment.setStatus(PaymentStatus.REFUNDED);
        payment.setRefundStatus(RefundStatus.PROCESSED);
        payment.setProviderRefundId("rfnd_original");

        assertThrows(
                BookingException.class,
                () -> finalizationService.finalizeRefund(
                        BOOKING_ID, RefundStatus.PROCESSED, "rfnd_conflicting"));

        assertEquals(48, event.getAvailableTickets());
        verify(seatService, never()).releaseSeats(booking);
        verify(eventRepository, never()).save(event);
        verify(bookingRepository, never()).save(booking);
        verify(paymentRepository, never()).save(payment);

        InOrder order = inOrder(
                bookingRepository, eventRepository, entityManager, paymentRepository);
        order.verify(bookingRepository).findById(BOOKING_ID);
        order.verify(eventRepository).findByIdWithLock(EVENT_ID);
        order.verify(bookingRepository).findByIdWithLock(BOOKING_ID);
        order.verify(entityManager)
                .refresh(booking, LockModeType.PESSIMISTIC_WRITE);
        order.verify(paymentRepository).findByBookingId(BOOKING_ID);
    }

    @Test
    void finalizeRefund_pendingShouldPreserveBookingPaymentAndInventory() {
        finalizationService.finalizeRefund(
                BOOKING_ID, RefundStatus.PENDING, "rfnd_pending");

        assertEquals(BookingStatus.CANCELLATION_PENDING, booking.getStatus());
        assertEquals(PaymentStatus.SUCCESS, payment.getStatus());
        assertEquals(RefundStatus.PENDING, payment.getRefundStatus());
        assertEquals("rfnd_pending", payment.getProviderRefundId());
        assertEquals(48, event.getAvailableTickets());
        verify(seatService, never()).releaseSeats(booking);
        verify(eventRepository, never()).save(event);
    }

    @Test
    void finalizeRefund_failedShouldPreserveBookingPaymentAndInventory() {
        finalizationService.finalizeRefund(
                BOOKING_ID, RefundStatus.FAILED, "rfnd_failed");

        assertEquals(BookingStatus.CANCELLATION_PENDING, booking.getStatus());
        assertEquals(PaymentStatus.SUCCESS, payment.getStatus());
        assertEquals(RefundStatus.FAILED, payment.getRefundStatus());
        assertEquals("rfnd_failed", payment.getProviderRefundId());
        assertEquals(48, event.getAvailableTickets());
        verify(seatService, never()).releaseSeats(booking);
        verify(eventRepository, never()).save(event);
    }

    @Test
    void finalizeRefund_shouldRejectMissingBooking() {
        when(bookingRepository.findById(BOOKING_ID)).thenReturn(Optional.empty());

        assertThrows(
                BookingNotFoundException.class,
                () -> finalizationService.finalizeRefund(
                        BOOKING_ID, RefundStatus.PROCESSED, null));
    }

    @Test
    void finalizeRefund_shouldRejectMissingPayment() {
        when(paymentRepository.findByBookingId(BOOKING_ID)).thenReturn(Optional.empty());

        assertThrows(
                BookingException.class,
                () -> finalizationService.finalizeRefund(
                        BOOKING_ID, RefundStatus.PROCESSED, null));
        verify(seatService, never()).releaseSeats(booking);
    }

    @Test
    void finalizeRefund_shouldRejectInvalidBookingState() {
        booking.setStatus(BookingStatus.CONFIRMED);

        assertThrows(
                BookingException.class,
                () -> finalizationService.finalizeRefund(
                        BOOKING_ID, RefundStatus.PROCESSED, null));
        assertEquals(48, event.getAvailableTickets());
        verify(seatService, never()).releaseSeats(booking);
    }

    @Test
    void finalizeRefund_shouldAcquireLocksInRequiredOrder() {
        finalizationService.finalizeRefund(
                BOOKING_ID, RefundStatus.PENDING, null);

        InOrder order = inOrder(
                bookingRepository,
                eventRepository,
                entityManager,
                paymentRepository);
        order.verify(bookingRepository).findById(BOOKING_ID);
        order.verify(eventRepository).findByIdWithLock(EVENT_ID);
        order.verify(bookingRepository).findByIdWithLock(BOOKING_ID);
        order.verify(entityManager)
                .refresh(booking, LockModeType.PESSIMISTIC_WRITE);
        order.verify(paymentRepository).findByBookingId(BOOKING_ID);
    }

    @Test
    void finalizeRefund_shouldRejectInventoryAboveCapacityBeforeChangingState() {
        event.setAvailableTickets(49);

        assertThrows(
                BookingException.class,
                () -> finalizationService.finalizeRefund(
                        BOOKING_ID, RefundStatus.PROCESSED, null));

        assertEquals(49, event.getAvailableTickets());
        assertEquals(BookingStatus.CANCELLATION_PENDING, booking.getStatus());
        assertEquals(PaymentStatus.SUCCESS, payment.getStatus());
        verify(seatService, never()).releaseSeats(booking);
    }

    @Test
    void finalizeRefund_shouldNotChangeFinalizationStateWhenSeatReleaseFails() throws Exception {
        doThrow(new BookingException("seat release failed"))
                .when(seatService).releaseSeats(booking);

        assertThrows(
                BookingException.class,
                () -> finalizationService.finalizeRefund(
                        BOOKING_ID, RefundStatus.PROCESSED, "rfnd_123"));

        assertTrue(RefundFinalizationService.class
                .getMethod("finalizeRefund", Long.class, RefundStatus.class, String.class)
                .isAnnotationPresent(Transactional.class));
        assertEquals(BookingStatus.CANCELLATION_PENDING, booking.getStatus());
        assertEquals(PaymentStatus.SUCCESS, payment.getStatus());
        assertEquals(RefundStatus.PENDING, payment.getRefundStatus());
        assertEquals(48, event.getAvailableTickets());
    }
}
