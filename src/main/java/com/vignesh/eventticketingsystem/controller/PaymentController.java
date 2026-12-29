package com.vignesh.eventticketingsystem.controller;

import com.vignesh.eventticketingsystem.dto.BookingResponse;
import com.vignesh.eventticketingsystem.dto.PaymentVerificationRequest;
import com.vignesh.eventticketingsystem.exception.ErrorResponse;
import com.vignesh.eventticketingsystem.service.BookingService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/payments")
@SecurityRequirement(name = "bearerAuth")
public class PaymentController {

    private final BookingService bookingService;

    // Inject BookingService to handle the booking confirmation flow
    public PaymentController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    // Verify Razorpay payment and confirm the booking
    @Operation(
            summary = "Verify payment",
            description = "Verifies the Razorpay payment signature and confirms the booking."
    )
    @ApiResponse(
            responseCode = "200",
            description = "Payment verified and booking confirmed successfully"
    )
    @ApiResponse(
            responseCode = "400",
            description = "Invalid payment details or verification failed",
            content = @Content(
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @ApiResponse(
            responseCode = "404",
            description = "Booking not found",
            content = @Content(
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @ApiResponse(responseCode = "401", description = "Authentication required")
    @ApiResponse(responseCode = "403", description = "Not authorized to verify this booking")
    @PostMapping("/{bookingId}/verify")
    @ResponseStatus(HttpStatus.OK)
    public BookingResponse verifyPayment(
            @PathVariable Long bookingId,
            @Valid @RequestBody PaymentVerificationRequest request) {

        return bookingService.confirmPayment(bookingId, request);
    }
}
