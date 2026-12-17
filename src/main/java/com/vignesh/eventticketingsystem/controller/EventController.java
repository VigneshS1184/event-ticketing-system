package com.vignesh.eventticketingsystem.controller;

import com.vignesh.eventticketingsystem.dto.EventCreateRequest;
import com.vignesh.eventticketingsystem.dto.EventResponse;
import com.vignesh.eventticketingsystem.service.EventService;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.bind.annotation.GetMapping;
import java.util.List;

import org.springframework.web.bind.annotation.PathVariable;

import com.vignesh.eventticketingsystem.dto.EventUpdateRequest;
import org.springframework.web.bind.annotation.PutMapping;

import org.springframework.web.bind.annotation.DeleteMapping;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@RestController
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @PostMapping("/events")
    @ResponseStatus(HttpStatus.CREATED)
    public EventResponse createEvent(@Valid @RequestBody EventCreateRequest request) {
        return eventService.createEvent(request);
    }


    @GetMapping("/events")
    public List<EventResponse> getEvents() {
        return eventService.getAllEvents();
    }


    @GetMapping("/events/{id}")
    public EventResponse getEventById(@PathVariable Long id) {
        return eventService.getEventById(id);
    }


    @PutMapping("/events/{id}")
    public EventResponse updateEvent(
        @PathVariable Long id,
        @Valid
        @RequestBody EventUpdateRequest request) {

        return eventService.updateEvent(id, request);
    }

    @ResponseStatus(HttpStatus.NO_CONTENT)
    @DeleteMapping("/events/{id}")
    public void deleteEvent(@PathVariable Long id) {
        eventService.deleteEvent(id);
}
}