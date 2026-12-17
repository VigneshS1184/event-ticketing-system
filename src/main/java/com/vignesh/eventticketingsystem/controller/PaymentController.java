package com.vignesh.eventticketingsystem.controller;

import com.vignesh.eventticketingsystem.dto.BookingResponse;
import com.vignesh.eventticketingsystem.dto.PaymentVerificationRequest;
import com.vignesh.eventticketingsystem.service.BookingService;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/payments")
public class PaymentController {

    private final BookingService bookingService;

    // Inject BookingService to handle the booking confirmation flow
    public PaymentController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    // Verify Razorpay payment and confirm the booking
    @PostMapping("/{bookingId}/verify")
    @ResponseStatus(HttpStatus.OK)
    public BookingResponse verifyPayment(
            @PathVariable Long bookingId,
            @Valid @RequestBody PaymentVerificationRequest request) {

        return bookingService.confirmPayment(bookingId, request);
    }
}