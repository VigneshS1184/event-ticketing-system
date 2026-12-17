package com.vignesh.eventticketingsystem.controller;

import com.vignesh.eventticketingsystem.dto.BookingCreateRequest;
import com.vignesh.eventticketingsystem.dto.BookingDetailsResponse;
import com.vignesh.eventticketingsystem.dto.BookingResponse;
import com.vignesh.eventticketingsystem.dto.BookingUpdateRequest;
import com.vignesh.eventticketingsystem.service.BookingService;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
@RestController
@RequestMapping("/bookings")
// Tell Swagger that all booking endpoints require a JWT
@SecurityRequirement(name = "bearerAuth")
public class BookingController {

    private final BookingService bookingService;

    // Inject BookingService so the controller can delegate booking logic
    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    // Create a new booking
    @ResponseStatus(HttpStatus.CREATED)
    @PostMapping
    public BookingResponse createBooking(
            @Valid @RequestBody BookingCreateRequest request) {

        return bookingService.createBooking(request);
    }

    

    // Get one booking with its event details
    @GetMapping("/{id}")
    public BookingDetailsResponse getBookingById(@PathVariable Long id) {
        return bookingService.getBookingById(id);
    }

    // Get all bookings made by the current MVP user
    @GetMapping
    public List<BookingDetailsResponse> getMyBookings() {
        return bookingService.getMyBookings();
    }
    
    @PutMapping("/{id}")
    public BookingResponse updateBooking(
            @PathVariable Long id,
            @Valid @RequestBody BookingUpdateRequest request) {

        return bookingService.updateBooking(id, request);
    }

    // Cancel a booking belonging to the current user
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelBooking(@PathVariable Long id) {
        bookingService.cancelBooking(id);
    }
}