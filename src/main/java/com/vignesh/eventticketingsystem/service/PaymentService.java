package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.Payment;
import com.vignesh.eventticketingsystem.entity.PaymentStatus;
import com.vignesh.eventticketingsystem.entity.RefundStatus;
import com.vignesh.eventticketingsystem.repository.PaymentRepository;
import com.vignesh.eventticketingsystem.exception.BookingException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import com.vignesh.eventticketingsystem.dto.PaymentOrderResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import com.razorpay.Utils;
import com.vignesh.eventticketingsystem.dto.PaymentVerificationRequest;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import org.json.JSONObject;
import java.util.UUID;
@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final RazorpayClient razorpayClient;
    // Inject the public Razorpay Key ID from application.properties
        @Value("${razorpay.key.id}")
        private String razorpayKeyId;
        // Secret key is used only on the backend for signature verification
@Value("${razorpay.key.secret}")
private String razorpayKeySecret;

    // Inject PaymentRepository and RazorpayClient
public PaymentService(
        PaymentRepository paymentRepository,
        RazorpayClient razorpayClient) {

    this.paymentRepository = paymentRepository;
    this.razorpayClient = razorpayClient;
}


    // Create a payment when a booking is created
    // Create a Razorpay order when a booking is created
public PaymentOrderResponse createPayment(Booking booking){

    // Calculate total payment amount
    BigDecimal amount = booking.getEvent()
            .getTicketPrice()
            .multiply(BigDecimal.valueOf(booking.getQuantity()));

    try {
        // Razorpay expects the amount in paise (₹1 = 100 paise)
        long amountInPaise = amount
                .multiply(BigDecimal.valueOf(100))
                .longValueExact();

        // Prepare the Razorpay order details
        JSONObject orderRequest = new JSONObject();
        orderRequest.put("amount", amountInPaise);
        orderRequest.put("currency", "INR");
        orderRequest.put("receipt", "booking_" + booking.getId());

        // Create the order using Razorpay
        com.razorpay.Order razorpayOrder =
                razorpayClient.orders.create(orderRequest);

        // Create our local payment record
        Payment payment = new Payment();
        payment.setBooking(booking);
        payment.setAmount(amount);
        payment.setStatus(PaymentStatus.CREATED);
        payment.setProvider("RAZORPAY");
        payment.setProviderOrderId(razorpayOrder.get("id"));
        payment.setCreatedAt(LocalDateTime.now());

        // Save the payment and Razorpay order ID
        // Save payment details in our database
Payment savedPayment = paymentRepository.save(payment);

// Build the Checkout response
PaymentOrderResponse response = new PaymentOrderResponse();
response.setKeyId(razorpayKeyId);
response.setOrderId(savedPayment.getProviderOrderId());
response.setAmount(amountInPaise);
response.setCurrency("INR");

return response;

    } catch (RazorpayException e) {

        // Throw a runtime exception so the booking transaction rolls back
        throw new BookingException(
                "Unable to create Razorpay order: " + e.getMessage());
    }
}


    // Confirm a payment after successful payment
    // Confirm payment only after successful Razorpay signature verification
public Payment confirmPayment(
        Long bookingId,
        PaymentVerificationRequest request) {

    // Find the payment associated with this booking
    Payment payment = paymentRepository.findByBookingId(bookingId)
            .orElseThrow(() ->
                    new BookingException(
                            "Payment not found for booking: " + bookingId));

    // Only CREATED payments can be confirmed
    if (payment.getStatus() != PaymentStatus.CREATED) {
        throw new BookingException(
                "Only CREATED payments can be confirmed");
    }

    // Verify the Razorpay order and signature
    verifyPaymentSignature(payment, request);

    // Store the payment ID returned by Razorpay
    payment.setProviderPaymentId(request.getRazorpayPaymentId());

    // Mark payment as successful
    payment.setStatus(PaymentStatus.SUCCESS);

    // Save the verified payment
    return paymentRepository.save(payment);
}


    // Mark a payment as FAILED when the payment window expires
    public Payment failPayment(Long bookingId) {

    // Find the payment belonging to this booking
    Payment payment = paymentRepository.findByBookingId(bookingId)
            .orElseThrow(() ->
                    new BookingException(
                            "Payment not found for booking: " + bookingId));

    // If it is already not CREATED, leave it unchanged
    if (payment.getStatus() != PaymentStatus.CREATED) {
        return payment;
    }

    // Change payment status to FAILED
    payment.setStatus(PaymentStatus.FAILED);

    // Save updated payment
    return paymentRepository.save(payment);
}


    // Persist refund preparation before the provider request is made
    public Payment prepareRefund(Long bookingId) {

    Payment payment = paymentRepository.findByBookingId(bookingId)
            .orElseThrow(() ->
                    new BookingException(
                            "Payment not found for booking: " + bookingId));

    if (payment.getStatus() != PaymentStatus.SUCCESS) {
        throw new BookingException(
                "Only successful payments can be refunded");
    }

    if (payment.getRefundStatus() == RefundStatus.PENDING) {
        throw new BookingException("Refund is already pending");
    }
    if (payment.getRefundStatus() == RefundStatus.PROCESSED) {
        throw new BookingException("Refund has already been processed");
    }

    if (payment.getRefundIdempotencyKey() == null
            || payment.getRefundIdempotencyKey().isBlank()) {
        payment.setRefundIdempotencyKey(UUID.randomUUID().toString());
    }

    payment.setRefundStatus(RefundStatus.PENDING);
    return paymentRepository.save(payment);
}

// Verify that the payment signature genuinely came from Razorpay
public void verifyPaymentSignature(
        Payment payment,
        PaymentVerificationRequest request) {

    // Ensure the submitted order belongs to this payment
    if (!payment.getProviderOrderId()
            .equals(request.getRazorpayOrderId())) {

        throw new BookingException("Razorpay order ID mismatch");
    }

    try {
        // Prepare the values required by Razorpay's verification utility
        JSONObject attributes = new JSONObject();
        attributes.put("razorpay_order_id", request.getRazorpayOrderId());
        attributes.put("razorpay_payment_id", request.getRazorpayPaymentId());
        attributes.put("razorpay_signature", request.getRazorpaySignature());

        // Verify the signature using our secret key
        boolean isValid = Utils.verifyPaymentSignature(
                attributes,
                razorpayKeySecret
        );

        // Reject invalid signatures
        if (!isValid) {
            throw new BookingException("Invalid Razorpay payment signature");
        }

    } catch (RazorpayException e) {
        throw new BookingException("Payment signature verification failed");
    }
}
}
