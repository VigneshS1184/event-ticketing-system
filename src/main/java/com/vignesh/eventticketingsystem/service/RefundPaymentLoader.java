package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.dto.RefundRequest;
import com.vignesh.eventticketingsystem.entity.Payment;
import com.vignesh.eventticketingsystem.entity.PaymentStatus;
import com.vignesh.eventticketingsystem.entity.RefundStatus;
import com.vignesh.eventticketingsystem.exception.BookingException;
import com.vignesh.eventticketingsystem.repository.PaymentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class RefundPaymentLoader {

    private final PaymentRepository paymentRepository;

    public RefundPaymentLoader(PaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    @Transactional(readOnly = true)
    public RefundRequest loadForRefund(Long bookingId) {
        Payment payment = paymentRepository.findByBookingIdForRefund(bookingId)
                .orElseThrow(() -> new BookingException(
                        "Payment not found for booking: " + bookingId));

        if (payment.getStatus() != PaymentStatus.SUCCESS) {
            throw new BookingException(
                    "Only successful payments can be refunded");
        }
        if (payment.getRefundStatus() != RefundStatus.PENDING) {
            throw new BookingException(
                    "Payment is not prepared for refund");
        }
        if (!StringUtils.hasText(payment.getProviderPaymentId())) {
            throw new BookingException(
                    "Razorpay payment ID is required for refund");
        }
        if (payment.getAmount() == null || payment.getAmount().signum() <= 0) {
            throw new BookingException(
                    "Payment amount must be positive");
        }
        if (!StringUtils.hasText(payment.getRefundIdempotencyKey())) {
            throw new BookingException(
                    "Refund idempotency key is required");
        }

        return new RefundRequest(
                payment.getProviderPaymentId(),
                payment.getAmount(),
                payment.getRefundIdempotencyKey());
    }
}
