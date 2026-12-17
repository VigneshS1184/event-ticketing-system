package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.exception.EventNotFoundException;
import com.vignesh.eventticketingsystem.repository.BookingRepository;
import com.vignesh.eventticketingsystem.repository.EventRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class BookingExpirationService {

    @PersistenceContext
    private EntityManager entityManager;

    private final BookingRepository bookingRepository;
    private final EventRepository eventRepository;
    private final PaymentService paymentService;
    private final SeatService seatService;

    public BookingExpirationService(
            BookingRepository bookingRepository,
            EventRepository eventRepository,
            PaymentService paymentService,
            SeatService seatService) {
        this.bookingRepository = bookingRepository;
        this.eventRepository = eventRepository;
        this.paymentService = paymentService;
        this.seatService = seatService;
    }

    @Transactional
    public void expireBooking(Long bookingId, LocalDateTime cutoff) {
        Booking initialBooking = bookingRepository.findById(bookingId)
                .orElse(null);
        if (initialBooking == null) {
            return;
        }

        Long eventId = initialBooking.getEvent().getId();
        Event event = eventRepository.findByIdWithLock(eventId)
                .orElseThrow(() -> new EventNotFoundException(
                        "Event not found with id: " + eventId));

        Booking booking = bookingRepository.findByIdWithLock(bookingId)
                .orElse(null);
        if (booking == null) {
            return;
        }

        entityManager.refresh(booking, LockModeType.PESSIMISTIC_WRITE);

        if (booking.getStatus() != BookingStatus.PENDING_PAYMENT
                || !booking.getExpiresAt().isBefore(cutoff)) {
            return;
        }

        event.setAvailableTickets(
                event.getAvailableTickets() + booking.getQuantity());
        seatService.releaseSeats(booking);
        paymentService.failPayment(booking.getId());
        booking.setStatus(BookingStatus.CANCELLED);

        eventRepository.save(event);
        bookingRepository.save(booking);
    }
}
