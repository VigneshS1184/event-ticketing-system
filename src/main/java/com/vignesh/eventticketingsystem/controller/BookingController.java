package com.vignesh.eventticketingsystem.controller;

import com.vignesh.eventticketingsystem.dto.BookingCreateRequest;
import com.vignesh.eventticketingsystem.dto.BookingDetailsResponse;
import com.vignesh.eventticketingsystem.dto.BookingResponse;
import com.vignesh.eventticketingsystem.dto.BookingUpdateRequest;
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

import java.util.List;

@RestController
@RequestMapping("/bookings")
@SecurityRequirement(name = "bearerAuth")
public class BookingController {

    private final BookingService bookingService;

    // Inject BookingService to handle booking operations
    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    // Create a new booking
    @Operation(
            summary = "Create a booking",
            description = "Creates a booking for the authenticated user."
    )
    @ApiResponse(responseCode = "201", description = "Booking created successfully")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid booking details or booking rule violation",
            content = @Content(
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @ApiResponse(responseCode = "401", description = "Authentication required")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BookingResponse createBooking(
            @Valid @RequestBody BookingCreateRequest request) {

        return bookingService.createBooking(request);
    }

    // Get one booking with its event details
    @Operation(
            summary = "Get booking by ID",
            description = "Retrieves a booking belonging to the authenticated user."
    )
    @ApiResponse(responseCode = "200", description = "Booking retrieved successfully")
    @ApiResponse(
            responseCode = "404",
            description = "Booking not found",
            content = @Content(
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @ApiResponse(responseCode = "401", description = "Authentication required")
    @GetMapping("/{id}")
    public BookingDetailsResponse getBookingById(@PathVariable Long id) {
        return bookingService.getBookingById(id);
    }

    // Get all bookings made by the current user
    @Operation(
            summary = "Get my bookings",
            description = "Retrieves all bookings belonging to the authenticated user."
    )
    @ApiResponse(responseCode = "200", description = "Bookings retrieved successfully")
    @ApiResponse(responseCode = "401", description = "Authentication required")
    @GetMapping
    public List<BookingDetailsResponse> getMyBookings() {
        return bookingService.getMyBookings();
    }

    // Update an existing booking
    @Operation(
            summary = "Update a booking",
            description = "Updates a booking belonging to the authenticated user."
    )
    @ApiResponse(responseCode = "200", description = "Booking updated successfully")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid booking details or booking rule violation",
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
    @PutMapping("/{id}")
    public BookingResponse updateBooking(
            @PathVariable Long id,
            @Valid @RequestBody BookingUpdateRequest request) {

        return bookingService.updateBooking(id, request);
    }

    // Cancel a booking belonging to the authenticated user
    @Operation(
            summary = "Cancel a booking",
            description = "Cancels a booking belonging to the authenticated user."
    )
    @ApiResponse(responseCode = "204", description = "Booking cancelled successfully")
    @ApiResponse(
            responseCode = "400",
            description = "Booking cancellation could not be completed",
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
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelBooking(@PathVariable Long id) {
        bookingService.cancelBooking(id);
    }
}