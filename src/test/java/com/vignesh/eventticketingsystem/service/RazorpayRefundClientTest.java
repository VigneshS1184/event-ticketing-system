package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.dto.RazorpayRefundResult;
import com.vignesh.eventticketingsystem.dto.RefundRequest;
import com.vignesh.eventticketingsystem.entity.RefundStatus;
import com.vignesh.eventticketingsystem.exception.RazorpayRefundOutcomeUnknownException;
import com.vignesh.eventticketingsystem.exception.RazorpayRefundRejectedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.ExpectedCount.twice;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.OK;

class RazorpayRefundClientTest {

    private static final String PAYMENT_ID = "pay_test_123";
    private static final String IDEMPOTENCY_KEY = "refund_key_123456";

    private MockRestServiceServer server;
    private RazorpayRefundClient refundClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        refundClient = new RazorpayRefundClient(builder, "test_key", "test_secret");
    }

    @Test
    void createRefund_shouldUsePaymentIdExactPaiseAndPersistedIdempotencyKey() {
        server.expect(twice(), requestTo(
                        "https://api.razorpay.com/v1/payments/" + PAYMENT_ID + "/refund"))
                .andExpect(method(POST))
                .andExpect(header(
                        HttpHeaders.AUTHORIZATION,
                        "Basic " + Base64.getEncoder().encodeToString(
                                "test_key:test_secret".getBytes(StandardCharsets.UTF_8))))
                .andExpect(header("X-Refund-Idempotency", IDEMPOTENCY_KEY))
                .andExpect(content().string("{\"amount\":12345}"))
                .andRespond(withSuccess(
                        "{\"id\":\"rfnd_test_123\",\"status\":\"pending\"}",
                        MediaType.APPLICATION_JSON));

        RazorpayRefundResult result = refundClient.createRefund(refundRequest());
        RazorpayRefundResult retriedResult = refundClient.createRefund(refundRequest());

        assertEquals("rfnd_test_123", result.refundId());
        assertEquals(RefundStatus.PENDING, result.status());
        assertEquals(result, retriedResult);
        server.verify();
    }

    @Test
    void createRefund_shouldReportDefiniteProviderRejection() {
        server.expect(requestTo(
                        "https://api.razorpay.com/v1/payments/" + PAYMENT_ID + "/refund"))
                .andRespond(withStatus(BAD_REQUEST));

        RazorpayRefundRejectedException exception = assertThrows(
                RazorpayRefundRejectedException.class,
                () -> refundClient.createRefund(refundRequest()));

        assertEquals(400, exception.getStatusCode());
        server.verify();
    }

    @Test
    void createRefund_shouldReportAmbiguousServerFailure() {
        server.expect(requestTo(
                        "https://api.razorpay.com/v1/payments/" + PAYMENT_ID + "/refund"))
                .andRespond(withServerError());

        assertThrows(
                RazorpayRefundOutcomeUnknownException.class,
                () -> refundClient.createRefund(refundRequest()));
        server.verify();
    }

    @Test
    void createRefund_shouldReportAmbiguousNetworkFailure() {
        server.expect(requestTo(
                        "https://api.razorpay.com/v1/payments/" + PAYMENT_ID + "/refund"))
                .andRespond(request -> {
                    throw new IOException("simulated network timeout");
                });

        assertThrows(
                RazorpayRefundOutcomeUnknownException.class,
                () -> refundClient.createRefund(refundRequest()));
        server.verify();
    }

    @Test
    void createRefund_shouldRejectAmountThatCannotBeRepresentedInPaise() {
        RefundRequest refundRequest = new RefundRequest(
                PAYMENT_ID,
                new BigDecimal("1.001"),
                IDEMPOTENCY_KEY);

        assertThrows(
                IllegalArgumentException.class,
                () -> refundClient.createRefund(refundRequest));
        server.verify();
    }

    private RefundRequest refundRequest() {
        return new RefundRequest(
                PAYMENT_ID,
                new BigDecimal("123.45"),
                IDEMPOTENCY_KEY);
    }
}
