package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.exception.EventNotFoundException;
import com.vignesh.eventticketingsystem.repository.EventRepository;
import com.vignesh.eventticketingsystem.dto.EventCreateRequest;

import static org.mockito.Mockito.verify;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.dto.EventResponse;


import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventServiceTest {

    // Fake EventRepository so the test does not access PostgreSQL
    @Mock
    private EventRepository eventRepository;

    @Mock
    private SeatService seatService;

    // Create EventService and inject the fake repository into it
    @InjectMocks
    private EventService eventService;

    @Test
    void getEventById_shouldThrowException_whenEventDoesNotExist() {

        // Arrange: pretend the database cannot find event 999
        when(eventRepository.findById(999L))
                .thenReturn(Optional.empty());

        // Act + Assert: verify that the expected exception is thrown
        assertThrows(
                EventNotFoundException.class,
                () -> eventService.getEventById(999L)
        );
    }
    @Test
void getEventById_shouldReturnEvent_whenEventExists() {

    // Arrange: create a fake event
    Event event = new Event();
    event.setId(1L);
    event.setTitle("Chennai Music Fest");
    event.setLocation("Chennai");
    event.setTotalTickets(500);
    event.setAvailableTickets(494);

    // Tell Mockito that event ID 1 exists
    when(eventRepository.findById(1L))
            .thenReturn(Optional.of(event));

    // Act: call the real service method
    EventResponse response = eventService.getEventById(1L);

    // Assert: verify the service returned the correct data
    assertEquals(1L, response.getId());
    assertEquals("Chennai Music Fest", response.getTitle());
    assertEquals("Chennai", response.getLocation());
    assertEquals(500, response.getTotalTickets());
    assertEquals(494, response.getAvailableTickets());
}
@Test
void createEvent_shouldCreateAndReturnEvent() {

    // Arrange: prepare the event creation request
    EventCreateRequest request = new EventCreateRequest();
    request.setTitle("Chennai Tech Conference");
    request.setDescription("Technology conference");
    request.setLocation("Chennai");
    request.setTotalTickets(200);

    // Arrange: pretend the database saves the event and returns it with an ID
    Event savedEvent = new Event();
    savedEvent.setId(10L);
    savedEvent.setTitle("Chennai Tech Conference");
    savedEvent.setDescription("Technology conference");
    savedEvent.setLocation("Chennai");
    savedEvent.setTotalTickets(200);
    savedEvent.setAvailableTickets(200);

    when(eventRepository.save(org.mockito.ArgumentMatchers.any(Event.class)))
            .thenReturn(savedEvent);

    // Act: call the real service method
    EventResponse response = eventService.createEvent(request);

    // Verify that seats are generated for the newly created event
verify(seatService).createSeatsForEvent(savedEvent);

    // Assert: verify the returned response
    assertEquals(10L, response.getId());
    assertEquals("Chennai Tech Conference", response.getTitle());
    assertEquals(200, response.getTotalTickets());
    assertEquals(200, response.getAvailableTickets());

    // Assert: verify that the service actually saved the event
    verify(eventRepository).save(org.mockito.ArgumentMatchers.any(Event.class));
}
}