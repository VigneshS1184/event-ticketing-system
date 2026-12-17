package com.vignesh.eventticketingsystem.dto;

import com.vignesh.eventticketingsystem.entity.RefundStatus;

public record RazorpayRefundResult(String refundId, RefundStatus status) {
}
