package com.vignesh.eventticketingsystem.dto;

import java.math.BigDecimal;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PaymentOrderResponse {

    private String keyId;

    private String orderId;

    private Long amount; // Amount in paise for Razorpay Checkout

    private String currency;
}