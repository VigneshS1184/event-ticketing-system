
package com.vignesh.eventticketingsystem.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.vignesh.eventticketingsystem.service.RazorpayRefundClient;
import org.springframework.web.client.RestClient;

@Configuration
public class RazorpayConfig {

    // Inject Razorpay credentials from application.properties
    @Value("${razorpay.key.id}")
    private String keyId;

    @Value("${razorpay.key.secret}")
    private String keySecret;

    // Create a RazorpayClient bean for dependency injection
    @Bean
    public RazorpayClient razorpayClient() throws RazorpayException {
        return new RazorpayClient(keyId, keySecret);
    }

    @Bean
    public RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }

    @Bean
    public RazorpayRefundClient razorpayRefundClient(RestClient.Builder builder) {
        return new RazorpayRefundClient(builder, keyId, keySecret);
    }
}
