package com.vignesh.eventticketingsystem.controller;

import com.vignesh.eventticketingsystem.dto.EventCreateRequest;
import com.vignesh.eventticketingsystem.dto.EventResponse;
import com.vignesh.eventticketingsystem.dto.EventUpdateRequest;
import com.vignesh.eventticketingsystem.exception.ErrorResponse;
import com.vignesh.eventticketingsystem.service.EventService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

import jakarta.validation.Valid;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    // Create a new event (ADMIN only)
    @Operation(
            summary = "Create a new event",
            description = "Creates an event. Requires ADMIN authentication."
    )
    @ApiResponse(responseCode = "201", description = "Event created successfully")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid event details",
            content = @Content(
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @ApiResponse(responseCode = "401", description = "Authentication required")
    @ApiResponse(responseCode = "403", description = "Admin permission required")
    @PostMapping("/events")
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirement(name = "bearerAuth")
    public EventResponse createEvent(@Valid @RequestBody EventCreateRequest request) {
        return eventService.createEvent(request);
    }

    // Get all events (Public)
    @Operation(
            summary = "Get all events",
            description = "Returns a list of all available events. No authentication required."
    )
    @ApiResponse(responseCode = "200", description = "Events retrieved successfully")
    @GetMapping("/events")
    public List<EventResponse> getEvents() {
        return eventService.getAllEvents();
    }

    // Get an event by ID (Public)
    @Operation(
            summary = "Get event by ID",
            description = "Returns the details of a specific event. No authentication required."
    )
    @ApiResponse(responseCode = "200", description = "Event retrieved successfully")
    @ApiResponse(
            responseCode = "404",
            description = "Event not found",
            content = @Content(
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @GetMapping("/events/{id}")
    public EventResponse getEventById(@PathVariable Long id) {
        return eventService.getEventById(id);
    }

    // Update an event (ADMIN only)
    @Operation(
            summary = "Update an event",
            description = "Updates an existing event. Requires ADMIN authentication."
    )
    @ApiResponse(responseCode = "200", description = "Event updated successfully")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid event details",
            content = @Content(
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @ApiResponse(
            responseCode = "404",
            description = "Event not found",
            content = @Content(
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @ApiResponse(responseCode = "401", description = "Authentication required")
    @ApiResponse(responseCode = "403", description = "Admin permission required")
    @PutMapping("/events/{id}")
    @SecurityRequirement(name = "bearerAuth")
    public EventResponse updateEvent(
            @PathVariable Long id,
            @Valid @RequestBody EventUpdateRequest request) {
        return eventService.updateEvent(id, request);
    }

    // Delete an event (ADMIN only)
    @Operation(
            summary = "Delete an event",
            description = "Deletes an existing event. Requires ADMIN authentication."
    )
    @ApiResponse(responseCode = "204", description = "Event deleted successfully")
    @ApiResponse(
            responseCode = "404",
            description = "Event not found",
            content = @Content(
                    schema = @Schema(implementation = ErrorResponse.class)
            )
    )
    @ApiResponse(responseCode = "401", description = "Authentication required")
    @ApiResponse(responseCode = "403", description = "Admin permission required")
    @DeleteMapping("/events/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirement(name = "bearerAuth")
    public void deleteEvent(@PathVariable Long id) {
        eventService.deleteEvent(id);
    }
}
