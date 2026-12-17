package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.entity.Payment;
import com.vignesh.eventticketingsystem.entity.PaymentStatus;
import com.vignesh.eventticketingsystem.entity.RefundStatus;
import com.vignesh.eventticketingsystem.exception.BookingException;
import com.vignesh.eventticketingsystem.repository.PaymentRepository;
import com.razorpay.RazorpayClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private RazorpayClient razorpayClient;

    @InjectMocks
    private PaymentService paymentService;

    @Test
    void prepareRefund_shouldSetPendingAndGenerateKeyWithoutChangingPaymentStatus() {
        Payment payment = successfulPayment();
        when(paymentRepository.findByBookingId(BOOKING_ID))
                .thenReturn(Optional.of(payment));
        when(paymentRepository.save(payment)).thenReturn(payment);

        Payment preparedPayment = paymentService.prepareRefund(BOOKING_ID);

        assertEquals(PaymentStatus.SUCCESS, preparedPayment.getStatus());
        assertEquals(RefundStatus.PENDING, preparedPayment.getRefundStatus());
        assertNotNull(preparedPayment.getRefundIdempotencyKey());
        verify(paymentRepository).findByBookingId(BOOKING_ID);
        verify(paymentRepository).save(payment);
    }

    @Test
    void prepareRefund_shouldAllowFailedRefundAndPreserveExistingIdempotencyKey() {
        Payment payment = successfulPayment();
        payment.setRefundStatus(RefundStatus.FAILED);
        payment.setRefundIdempotencyKey("refund_existing_key_123");
        when(paymentRepository.findByBookingId(BOOKING_ID))
                .thenReturn(Optional.of(payment));
        when(paymentRepository.save(payment)).thenReturn(payment);

        Payment preparedPayment = paymentService.prepareRefund(BOOKING_ID);

        assertEquals("refund_existing_key_123", preparedPayment.getRefundIdempotencyKey());
        assertEquals(RefundStatus.PENDING, preparedPayment.getRefundStatus());
        assertEquals(PaymentStatus.SUCCESS, preparedPayment.getStatus());
    }

    @Test
    void prepareRefund_shouldRejectAlreadyPendingRefund() {
        Payment payment = successfulPayment();
        payment.setRefundStatus(RefundStatus.PENDING);
        when(paymentRepository.findByBookingId(BOOKING_ID))
                .thenReturn(Optional.of(payment));

        assertThrows(
                BookingException.class,
                () -> paymentService.prepareRefund(BOOKING_ID));

        assertEquals(RefundStatus.PENDING, payment.getRefundStatus());
        verify(paymentRepository, never()).save(payment);
    }

    @Test
    void prepareRefund_shouldRejectAlreadyProcessedRefund() {
        Payment payment = successfulPayment();
        payment.setRefundStatus(RefundStatus.PROCESSED);
        when(paymentRepository.findByBookingId(BOOKING_ID))
                .thenReturn(Optional.of(payment));

        assertThrows(
                BookingException.class,
                () -> paymentService.prepareRefund(BOOKING_ID));

        assertEquals(RefundStatus.PROCESSED, payment.getRefundStatus());
        verify(paymentRepository, never()).save(payment);
    }

    @Test
    void prepareRefund_shouldGenerateKeyWhenExistingKeyIsBlank() {
        Payment payment = successfulPayment();
        payment.setRefundIdempotencyKey("   ");
        when(paymentRepository.findByBookingId(BOOKING_ID))
                .thenReturn(Optional.of(payment));
        when(paymentRepository.save(payment)).thenReturn(payment);

        Payment preparedPayment = paymentService.prepareRefund(BOOKING_ID);

        assertNotNull(preparedPayment.getRefundIdempotencyKey());
        assertFalse(preparedPayment.getRefundIdempotencyKey().isBlank());
    }

    @Test
    void prepareRefund_shouldRejectPaymentThatIsNotSuccessful() {
        Payment payment = successfulPayment();
        payment.setStatus(PaymentStatus.CREATED);
        when(paymentRepository.findByBookingId(BOOKING_ID))
                .thenReturn(Optional.of(payment));

        assertThrows(
                BookingException.class,
                () -> paymentService.prepareRefund(BOOKING_ID));

        verify(paymentRepository).findByBookingId(BOOKING_ID);
    }

    private static final Long BOOKING_ID = 22L;

    private Payment successfulPayment() {
        Payment payment = new Payment();
        payment.setStatus(PaymentStatus.SUCCESS);
        return payment;
    }
}
