package com.vignesh.eventticketingsystem.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.exception.BookingException;
import com.vignesh.eventticketingsystem.repository.BookingRepository;
import com.vignesh.eventticketingsystem.repository.EventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingCancellationPreparationServiceTest {

    private static final Long BOOKING_ID = 22L;
    private static final Long USER_ID = 13L;
    private static final Long EVENT_ID = 9L;

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private EventRepository eventRepository;

    @Mock
    private PaymentService paymentService;

    @Mock
    private EntityManager entityManager;

    private BookingCancellationPreparationService preparationService;
    private Booking booking;
    private Event event;

    @BeforeEach
    void setUp() {
        preparationService = new BookingCancellationPreparationService(
                bookingRepository,
                eventRepository,
                paymentService);
        ReflectionTestUtils.setField(
                preparationService, "entityManager", entityManager);

        event = new Event();
        event.setId(EVENT_ID);
        event.setAvailableTickets(48);

        booking = new Booking();
        booking.setId(BOOKING_ID);
        booking.setEvent(event);
        booking.setQuantity(2);
        booking.setSelectedSeats(List.of("A1", "A2"));
        booking.setStatus(BookingStatus.CONFIRMED);

        when(bookingRepository.findByIdAndUserId(BOOKING_ID, USER_ID))
                .thenReturn(Optional.of(booking));
        lenient().when(eventRepository.findByIdWithLock(EVENT_ID))
                .thenReturn(Optional.of(event));
        lenient().when(bookingRepository.findByIdAndUserIdWithLock(BOOKING_ID, USER_ID))
                .thenReturn(Optional.of(booking));
    }

    @Test
    void prepareCancellation_shouldMarkBookingPendingAndPreserveInventoryAndSeats() {
        preparationService.prepareCancellation(BOOKING_ID, USER_ID);

        assertEquals(BookingStatus.CANCELLATION_PENDING, booking.getStatus());
        assertEquals(48, event.getAvailableTickets());
        assertEquals(List.of("A1", "A2"), booking.getSelectedSeats());

        InOrder lockOrder = inOrder(
                bookingRepository,
                eventRepository,
                entityManager,
                paymentService);
        lockOrder.verify(bookingRepository).findByIdAndUserId(BOOKING_ID, USER_ID);
        lockOrder.verify(eventRepository).findByIdWithLock(EVENT_ID);
        lockOrder.verify(bookingRepository)
                .findByIdAndUserIdWithLock(BOOKING_ID, USER_ID);
        lockOrder.verify(entityManager)
                .refresh(booking, LockModeType.PESSIMISTIC_WRITE);
        lockOrder.verify(paymentService).prepareRefund(BOOKING_ID);
        verify(bookingRepository).save(booking);
        verify(eventRepository, never()).save(event);
    }

    @Test
    void prepareCancellation_shouldRejectBookingThatIsNotConfirmed() {
        booking.setStatus(BookingStatus.PENDING_PAYMENT);

        assertThrows(
                BookingException.class,
                () -> preparationService.prepareCancellation(BOOKING_ID, USER_ID));

        verify(eventRepository, never()).findByIdWithLock(EVENT_ID);
        verify(paymentService, never()).prepareRefund(BOOKING_ID);
        verify(bookingRepository, never()).save(booking);
    }

    @Test
    void prepareCancellation_shouldRejectStatusRefreshedAfterBookingLock() {
        doAnswer(invocation -> {
            booking.setStatus(BookingStatus.CANCELLATION_PENDING);
            return null;
        }).when(entityManager).refresh(booking, LockModeType.PESSIMISTIC_WRITE);

        assertThrows(
                BookingException.class,
                () -> preparationService.prepareCancellation(BOOKING_ID, USER_ID));

        verify(entityManager).refresh(booking, LockModeType.PESSIMISTIC_WRITE);
        verify(paymentService, never()).prepareRefund(BOOKING_ID);
        verify(bookingRepository, never()).save(booking);
    }

    @Test
    void prepareCancellation_shouldNotChangeBookingWhenPaymentIsNotSuccessful() {
        when(paymentService.prepareRefund(BOOKING_ID))
                .thenThrow(new BookingException("Only successful payments can be refunded"));

        assertThrows(
                BookingException.class,
                () -> preparationService.prepareCancellation(BOOKING_ID, USER_ID));

        assertEquals(BookingStatus.CONFIRMED, booking.getStatus());
        assertEquals(48, event.getAvailableTickets());
        verify(bookingRepository, never()).save(booking);
    }
}
