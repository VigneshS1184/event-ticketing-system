package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.dto.RefundRequest;
import com.vignesh.eventticketingsystem.entity.Payment;
import com.vignesh.eventticketingsystem.entity.PaymentStatus;
import com.vignesh.eventticketingsystem.entity.RefundStatus;
import com.vignesh.eventticketingsystem.exception.BookingException;
import com.vignesh.eventticketingsystem.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefundPaymentLoaderTest {

    private static final Long BOOKING_ID = 22L;
    private static final String PAYMENT_ID = "pay_test_123";
    private static final String IDEMPOTENCY_KEY = "refund_key_123456";

    @Mock
    private PaymentRepository paymentRepository;

    private RefundPaymentLoader loader;
    private Payment payment;

    @BeforeEach
    void setUp() {
        loader = new RefundPaymentLoader(paymentRepository);
        payment = new Payment();
        payment.setProviderPaymentId(PAYMENT_ID);
        payment.setAmount(new BigDecimal("123.45"));
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setRefundStatus(RefundStatus.PENDING);
        payment.setRefundIdempotencyKey(IDEMPOTENCY_KEY);
    }

    @Test
    void loadForRefund_shouldReturnPersistedRefundFieldsAsDto() {
        when(paymentRepository.findByBookingIdForRefund(BOOKING_ID))
                .thenReturn(Optional.of(payment));

        RefundRequest request = loader.loadForRefund(BOOKING_ID);

        assertEquals(PAYMENT_ID, request.providerPaymentId());
        assertEquals(new BigDecimal("123.45"), request.amount());
        assertEquals(IDEMPOTENCY_KEY, request.refundIdempotencyKey());
        assertEquals(IDEMPOTENCY_KEY, payment.getRefundIdempotencyKey());
        verify(paymentRepository).findByBookingIdForRefund(BOOKING_ID);
    }

    @Test
    void loadForRefund_shouldRejectMissingPayment() {
        when(paymentRepository.findByBookingIdForRefund(BOOKING_ID))
                .thenReturn(Optional.empty());

        assertThrows(BookingException.class, () -> loader.loadForRefund(BOOKING_ID));
    }

    @Test
    void loadForRefund_shouldRejectPaymentThatIsNotSuccessful() {
        payment.setStatus(PaymentStatus.CREATED);
        when(paymentRepository.findByBookingIdForRefund(BOOKING_ID))
                .thenReturn(Optional.of(payment));

        assertThrows(BookingException.class, () -> loader.loadForRefund(BOOKING_ID));
    }

    @Test
    void loadForRefund_shouldRejectPaymentThatIsNotPending() {
        payment.setRefundStatus(RefundStatus.FAILED);
        when(paymentRepository.findByBookingIdForRefund(BOOKING_ID))
                .thenReturn(Optional.of(payment));

        assertThrows(BookingException.class, () -> loader.loadForRefund(BOOKING_ID));
    }

    @Test
    void loadForRefund_shouldRejectMissingProviderPaymentId() {
        payment.setProviderPaymentId(" ");
        when(paymentRepository.findByBookingIdForRefund(BOOKING_ID))
                .thenReturn(Optional.of(payment));

        assertThrows(BookingException.class, () -> loader.loadForRefund(BOOKING_ID));
    }

    @Test
    void loadForRefund_shouldRejectNonPositiveAmount() {
        payment.setAmount(BigDecimal.ZERO);
        when(paymentRepository.findByBookingIdForRefund(BOOKING_ID))
                .thenReturn(Optional.of(payment));

        assertThrows(BookingException.class, () -> loader.loadForRefund(BOOKING_ID));
    }

    @Test
    void loadForRefund_shouldRejectMissingIdempotencyKeyWithoutGeneratingOne() {
        payment.setRefundIdempotencyKey(" ");
        when(paymentRepository.findByBookingIdForRefund(BOOKING_ID))
                .thenReturn(Optional.of(payment));

        assertThrows(BookingException.class, () -> loader.loadForRefund(BOOKING_ID));
        assertEquals(" ", payment.getRefundIdempotencyKey());
    }
}
