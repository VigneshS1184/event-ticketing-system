package com.vignesh.eventticketingsystem.dto;

import java.math.BigDecimal;

public record RefundRequest(
        String providerPaymentId,
        BigDecimal amount,
        String refundIdempotencyKey) {
}
