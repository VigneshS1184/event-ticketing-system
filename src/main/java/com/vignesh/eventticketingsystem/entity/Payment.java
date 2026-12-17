
package com.vignesh.eventticketingsystem.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "payments")
public class Payment {

    @Id
    @GeneratedValue
    private Long id;

    @ManyToOne
    @JoinColumn(name = "booking_id", unique = true)
    private Booking booking;

    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    private PaymentStatus status;

    private String provider;

    // Razorpay order ID received when creating an order
    private String providerOrderId;

    // Razorpay payment ID received after successful payment
    private String providerPaymentId;

    private String providerRefundId;

    @Enumerated(EnumType.STRING)
    private RefundStatus refundStatus;

    private String refundIdempotencyKey;

    private LocalDateTime createdAt;
}
