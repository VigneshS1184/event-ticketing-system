package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.repository.BookingRepository;
import com.vignesh.eventticketingsystem.repository.EventRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingExpirationServiceTest {

    private static final Long BOOKING_ID = 200L;
    private static final Long EVENT_ID = 2L;

    @Mock
    private BookingRepository bookingRepository;
    @Mock
    private EventRepository eventRepository;
    @Mock
    private PaymentService paymentService;
    @Mock
    private SeatService seatService;
    @Mock
    private EntityManager entityManager;

    private BookingExpirationService expirationService;
    private Booking booking;
    private Event event;
    private LocalDateTime cutoff;

    @BeforeEach
    void setUp() {
        expirationService = new BookingExpirationService(
                bookingRepository, eventRepository, paymentService, seatService);
        ReflectionTestUtils.setField(expirationService, "entityManager", entityManager);

        cutoff = LocalDateTime.now();
        event = new Event();
        event.setId(EVENT_ID);
        event.setAvailableTickets(98);

        booking = new Booking();
        booking.setId(BOOKING_ID);
        booking.setEvent(event);
        booking.setQuantity(2);
        booking.setStatus(BookingStatus.PENDING_PAYMENT);
        booking.setExpiresAt(cutoff.minusMinutes(1));

        when(bookingRepository.findById(BOOKING_ID))
                .thenReturn(Optional.of(booking));
        lenient().when(eventRepository.findByIdWithLock(EVENT_ID))
                .thenReturn(Optional.of(event));
        lenient().when(bookingRepository.findByIdWithLock(BOOKING_ID))
                .thenReturn(Optional.of(booking));
    }

    @Test
    void expireBooking_shouldCancelAndReleaseAnExpiredBooking() {
        expirationService.expireBooking(BOOKING_ID, cutoff);

        assertEquals(BookingStatus.CANCELLED, booking.getStatus());
        assertEquals(100, event.getAvailableTickets());
        verify(seatService).releaseSeats(booking);
        verify(paymentService).failPayment(BOOKING_ID);
        verify(eventRepository).save(event);
        verify(bookingRepository).save(booking);

        InOrder order = inOrder(
                bookingRepository, eventRepository, entityManager,
                seatService, paymentService);
        order.verify(bookingRepository).findById(BOOKING_ID);
        order.verify(eventRepository).findByIdWithLock(EVENT_ID);
        order.verify(bookingRepository).findByIdWithLock(BOOKING_ID);
        order.verify(entityManager)
                .refresh(booking, LockModeType.PESSIMISTIC_WRITE);
        order.verify(seatService).releaseSeats(booking);
        order.verify(paymentService).failPayment(BOOKING_ID);
    }

    @Test
    void expireBooking_shouldSkipWhenRefreshShowsBookingConfirmed() {
        doAnswer(invocation -> {
            booking.setStatus(BookingStatus.CONFIRMED);
            return null;
        }).when(entityManager).refresh(booking, LockModeType.PESSIMISTIC_WRITE);

        expirationService.expireBooking(BOOKING_ID, cutoff);

        assertEquals(BookingStatus.CONFIRMED, booking.getStatus());
        verify(seatService, never()).releaseSeats(booking);
        verify(paymentService, never()).failPayment(BOOKING_ID);
        verify(eventRepository, never()).save(event);
        verify(bookingRepository, never()).save(booking);
    }

    @Test
    void expireBooking_shouldSkipWhenRefreshShowsExpiryIsNotBeforeCutoff() {
        doAnswer(invocation -> {
            booking.setExpiresAt(cutoff.plusMinutes(1));
            return null;
        }).when(entityManager).refresh(booking, LockModeType.PESSIMISTIC_WRITE);

        expirationService.expireBooking(BOOKING_ID, cutoff);

        verify(seatService, never()).releaseSeats(booking);
        verify(paymentService, never()).failPayment(BOOKING_ID);
        verify(eventRepository, never()).save(event);
        verify(bookingRepository, never()).save(booking);
    }

    @Test
    void expireBooking_shouldSkipWhenBookingDisappearsBeforeProcessing() {
        when(bookingRepository.findById(BOOKING_ID)).thenReturn(Optional.empty());

        expirationService.expireBooking(BOOKING_ID, cutoff);

        verify(eventRepository, never()).findByIdWithLock(EVENT_ID);
        verify(bookingRepository, never()).findByIdWithLock(BOOKING_ID);
    }
}
