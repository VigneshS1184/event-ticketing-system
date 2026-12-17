package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.entity.Payment;
import com.vignesh.eventticketingsystem.entity.PaymentStatus;
import com.vignesh.eventticketingsystem.entity.RefundStatus;
import com.vignesh.eventticketingsystem.exception.BookingException;
import com.vignesh.eventticketingsystem.exception.BookingNotFoundException;
import com.vignesh.eventticketingsystem.exception.EventNotFoundException;
import com.vignesh.eventticketingsystem.repository.BookingRepository;
import com.vignesh.eventticketingsystem.repository.EventRepository;
import com.vignesh.eventticketingsystem.repository.PaymentRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class RefundFinalizationService {

    @PersistenceContext
    private EntityManager entityManager;

    private final BookingRepository bookingRepository;
    private final EventRepository eventRepository;
    private final PaymentRepository paymentRepository;
    private final SeatService seatService;

    public RefundFinalizationService(
            BookingRepository bookingRepository,
            EventRepository eventRepository,
            PaymentRepository paymentRepository,
            SeatService seatService) {
        this.bookingRepository = bookingRepository;
        this.eventRepository = eventRepository;
        this.paymentRepository = paymentRepository;
        this.seatService = seatService;
    }

    @Transactional
    public void finalizeRefund(
            Long bookingId,
            RefundStatus refundStatus,
            String providerRefundId) {
        if (refundStatus == null) {
            throw new BookingException("Refund status is required");
        }

        Booking initialBooking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new BookingNotFoundException(
                        "Booking not found with id: " + bookingId));
        Long eventId = initialBooking.getEvent().getId();

        Event event = eventRepository.findByIdWithLock(eventId)
                .orElseThrow(() -> new EventNotFoundException(
                        "Event not found with id: " + eventId));
        Booking booking = bookingRepository.findByIdWithLock(bookingId)
                .orElseThrow(() -> new BookingNotFoundException(
                        "Booking not found with id: " + bookingId));
        entityManager.refresh(booking, LockModeType.PESSIMISTIC_WRITE);
        Payment payment = paymentRepository.findByBookingId(bookingId)
                .orElseThrow(() -> new BookingException(
                        "Payment not found for booking: " + bookingId));

        validateProviderRefundId(payment, providerRefundId);

        if (isAlreadyFinalized(booking, payment)) {
            if (refundStatus == RefundStatus.PROCESSED) {
                if (!StringUtils.hasText(payment.getProviderRefundId())
                        && StringUtils.hasText(providerRefundId)) {
                    storeProviderRefundId(payment, providerRefundId);
                    paymentRepository.save(payment);
                }
                return;
            }
            throw new BookingException(
                    "Finalized booking cannot accept a non-processed refund status");
        }

        if (booking.getStatus() != BookingStatus.CANCELLATION_PENDING) {
            throw new BookingException(
                    "Booking is not pending cancellation");
        }
        if (payment.getStatus() != PaymentStatus.SUCCESS) {
            throw new BookingException(
                    "Only successful payments can be finalized for refund");
        }
        validateRefundTransition(payment, refundStatus);

        if (refundStatus == RefundStatus.PROCESSED) {
            int restoredAvailability = calculateRestoredAvailability(event, booking);

            seatService.releaseSeats(booking);

            payment.setStatus(PaymentStatus.REFUNDED);
            payment.setRefundStatus(RefundStatus.PROCESSED);
            storeProviderRefundId(payment, providerRefundId);
            booking.setStatus(BookingStatus.CANCELLED);
            event.setAvailableTickets(restoredAvailability);

            paymentRepository.save(payment);
            bookingRepository.save(booking);
            eventRepository.save(event);
            return;
        }

        payment.setRefundStatus(refundStatus);
        storeProviderRefundId(payment, providerRefundId);
        paymentRepository.save(payment);
    }

    private static boolean isAlreadyFinalized(Booking booking, Payment payment) {
        return booking.getStatus() == BookingStatus.CANCELLED
                && payment.getStatus() == PaymentStatus.REFUNDED
                && payment.getRefundStatus() == RefundStatus.PROCESSED;
    }

    private static void validateRefundTransition(
            Payment payment,
            RefundStatus requestedStatus) {
        RefundStatus currentStatus = payment.getRefundStatus();

        if (requestedStatus == RefundStatus.PROCESSED
                && currentStatus != RefundStatus.PENDING) {
            throw new BookingException(
                    "Payment is not pending refund finalization");
        }
        if (requestedStatus == RefundStatus.PENDING
                && currentStatus != RefundStatus.PENDING) {
            throw new BookingException(
                    "Refund status cannot be changed back to pending");
        }
        if (requestedStatus == RefundStatus.FAILED
                && currentStatus != RefundStatus.PENDING
                && currentStatus != RefundStatus.FAILED) {
            throw new BookingException(
                    "Payment is not eligible for failed refund status");
        }
    }

    private static void validateProviderRefundId(
            Payment payment,
            String providerRefundId) {
        if (StringUtils.hasText(providerRefundId)
                && StringUtils.hasText(payment.getProviderRefundId())
                && !payment.getProviderRefundId().equals(providerRefundId)) {
            throw new BookingException(
                    "Provider refund ID does not match the stored refund");
        }
    }

    private static void storeProviderRefundId(
            Payment payment,
            String providerRefundId) {
        if (StringUtils.hasText(providerRefundId)) {
            payment.setProviderRefundId(providerRefundId);
        }
    }

    private static int calculateRestoredAvailability(Event event, Booking booking) {
        Integer availableTickets = event.getAvailableTickets();
        Integer totalTickets = event.getTotalTickets();
        Integer quantity = booking.getQuantity();

        if (availableTickets == null
                || totalTickets == null
                || quantity == null
                || availableTickets < 0
                || totalTickets < 0
                || quantity <= 0
                || availableTickets > totalTickets) {
            throw new BookingException(
                    "Event inventory or booking quantity is invalid");
        }

        final int restoredAvailability;
        try {
            restoredAvailability = Math.addExact(availableTickets, quantity);
        } catch (ArithmeticException exception) {
            throw new BookingException("Restored event inventory exceeds capacity");
        }

        if (restoredAvailability > totalTickets) {
            throw new BookingException("Restored event inventory exceeds capacity");
        }
        return restoredAvailability;
    }
}
