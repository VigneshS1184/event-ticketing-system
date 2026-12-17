package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.dto.RazorpayRefundResult;
import com.vignesh.eventticketingsystem.dto.RefundRequest;
import com.vignesh.eventticketingsystem.entity.RefundStatus;
import com.vignesh.eventticketingsystem.exception.RazorpayRefundOutcomeUnknownException;
import com.vignesh.eventticketingsystem.exception.RazorpayRefundRejectedException;
import org.springframework.http.HttpStatusCode;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;

public class RazorpayRefundClient {

    private static final String RAZORPAY_API_BASE_URL = "https://api.razorpay.com/v1";
    private static final BigDecimal PAISE_PER_RUPEE = BigDecimal.valueOf(100);

    private final RestClient restClient;
    private final String keyId;
    private final String keySecret;

    public RazorpayRefundClient(
            RestClient.Builder builder,
            String keyId,
            String keySecret) {

        this.restClient = builder.baseUrl(RAZORPAY_API_BASE_URL).build();
        this.keyId = keyId;
        this.keySecret = keySecret;
    }

    public RazorpayRefundResult createRefund(RefundRequest refundRequest) {
        String paymentId = requireText(
                refundRequest.providerPaymentId(), "providerPaymentId");
        String idempotencyKey = requireText(
                refundRequest.refundIdempotencyKey(), "refundIdempotencyKey");
        if (!idempotencyKey.matches("[A-Za-z0-9_-]{10,}")) {
            throw new IllegalArgumentException(
                    "refundIdempotencyKey must be at least 10 alphanumeric, hyphen, or underscore characters");
        }
        long amountInPaise = toPaise(refundRequest.amount());

        try {
            Map<?, ?> response = restClient.post()
                    .uri("/payments/{paymentId}/refund", paymentId)
                    .headers(headers -> {
                        headers.setBasicAuth(keyId, keySecret);
                        headers.set("X-Refund-Idempotency", idempotencyKey);
                    })
                    .body(Map.of("amount", amountInPaise))
                    .retrieve()
                    .onStatus(
                            status -> isDefiniteRejection(status),
                            (request, providerResponse) -> {
                                throw new RazorpayRefundRejectedException(
                                        providerResponse.getStatusCode().value(),
                                        "Razorpay rejected the refund request");
                            })
                    .body(Map.class);

            return toResult(response);
        } catch (RazorpayRefundRejectedException exception) {
            throw exception;
        } catch (RestClientException exception) {
            throw new RazorpayRefundOutcomeUnknownException(
                    "Unable to determine whether Razorpay accepted the refund",
                    exception);
        }
    }

    private static boolean isDefiniteRejection(HttpStatusCode status) {
        return status.is4xxClientError()
                && status.value() != 408
                && status.value() != 409;
    }

    private static long toPaise(BigDecimal amountInRupees) {
        if (amountInRupees == null || amountInRupees.signum() <= 0) {
            throw new IllegalArgumentException("Payment amount must be positive");
        }

        try {
            return amountInRupees.multiply(PAISE_PER_RUPEE).longValueExact();
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException(
                    "Payment amount cannot be represented exactly in paise",
                    exception);
        }
    }

    private static String requireText(String value, String fieldName) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalArgumentException(fieldName + " is required");
        }
        return value;
    }

    private static RazorpayRefundResult toResult(Map<?, ?> response) {
        if (response == null
                || !(response.get("id") instanceof String refundId)
                || !StringUtils.hasText(refundId)
                || !(response.get("status") instanceof String status)) {
            throw new RazorpayRefundOutcomeUnknownException(
                    "Razorpay returned an incomplete refund response",
                    null);
        }

        try {
            RefundStatus refundStatus = RefundStatus.valueOf(
                    status.toUpperCase(Locale.ROOT));
            return new RazorpayRefundResult(refundId, refundStatus);
        } catch (IllegalArgumentException exception) {
            throw new RazorpayRefundOutcomeUnknownException(
                    "Razorpay returned an unrecognized refund status",
                    exception);
        }
    }
}
