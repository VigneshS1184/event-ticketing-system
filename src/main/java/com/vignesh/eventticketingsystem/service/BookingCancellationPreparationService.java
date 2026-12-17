package com.vignesh.eventticketingsystem.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import com.vignesh.eventticketingsystem.exception.BookingException;
import com.vignesh.eventticketingsystem.exception.BookingNotFoundException;
import com.vignesh.eventticketingsystem.exception.EventNotFoundException;
import com.vignesh.eventticketingsystem.repository.BookingRepository;
import com.vignesh.eventticketingsystem.repository.EventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookingCancellationPreparationService {

    @PersistenceContext
    private EntityManager entityManager;

    private final BookingRepository bookingRepository;
    private final EventRepository eventRepository;
    private final PaymentService paymentService;

    public BookingCancellationPreparationService(
            BookingRepository bookingRepository,
            EventRepository eventRepository,
            PaymentService paymentService) {
        this.bookingRepository = bookingRepository;
        this.eventRepository = eventRepository;
        this.paymentService = paymentService;
    }

    @Transactional
    public void prepareCancellation(Long bookingId, Long userId) {
        Booking initialBooking = bookingRepository.findByIdAndUserId(
                        bookingId,
                        userId)
                .orElseThrow(() -> new BookingNotFoundException(
                        "Booking not found with id: " + bookingId));

        if (initialBooking.getStatus() != BookingStatus.CONFIRMED) {
            throw new BookingException(
                    "Only confirmed bookings can be cancelled");
        }

        Long eventId = initialBooking.getEvent().getId();
        eventRepository.findByIdWithLock(eventId)
                .orElseThrow(() -> new EventNotFoundException(
                        "Event not found with id: " + eventId));

        Booking booking = bookingRepository.findByIdAndUserIdWithLock(
                        bookingId,
                        userId)
                .orElseThrow(() -> new BookingNotFoundException(
                        "Booking not found with id: " + bookingId));

        entityManager.refresh(booking, LockModeType.PESSIMISTIC_WRITE);

        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new BookingException(
                    "Only confirmed bookings can be cancelled");
        }

        paymentService.prepareRefund(bookingId);

        booking.setStatus(BookingStatus.CANCELLATION_PENDING);
        bookingRepository.save(booking);
    }
}
