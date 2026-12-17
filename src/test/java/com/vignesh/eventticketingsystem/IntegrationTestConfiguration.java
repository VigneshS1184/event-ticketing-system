package com.vignesh.eventticketingsystem;

import java.util.concurrent.atomic.AtomicLong;

import com.razorpay.Order;
import com.razorpay.OrderClient;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import org.json.JSONObject;
import org.mockito.Mockito;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@TestConfiguration(proxyBeanMethods = false)
@Profile("test")
class IntegrationTestConfiguration {

    private static final AtomicLong ORDER_SEQUENCE = new AtomicLong();

    static void stubRazorpayOrderCreation(RazorpayClient client)
            throws RazorpayException {
        OrderClient orders = Mockito.mock(OrderClient.class);

        when(orders.create(any(JSONObject.class))).thenAnswer(invocation -> {
            String orderId = "order_test_" + ORDER_SEQUENCE.incrementAndGet();
            return new Order(new JSONObject().put("id", orderId));
        });

        // PaymentService still runs normally; only the SDK's network boundary is mocked.
        client.orders = orders;
    }

    @Bean
    @Profile("test")
    JwtDecoder integrationTestJwtDecoder() {
        return token -> {
            throw new JwtException(
                    "JWT decoding is not used in the integration-test profile");
        };
    }
}
