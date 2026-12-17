package com.vignesh.eventticketingsystem.controller;

import com.vignesh.eventticketingsystem.service.EventService;
import com.vignesh.eventticketingsystem.dto.EventResponse;
import com.vignesh.eventticketingsystem.dto.EventUpdateRequest;
import static org.springframework.test.web.servlet.result.MockMvcResultHandlers.print;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import java.util.List;
import com.vignesh.eventticketingsystem.dto.EventCreateRequest;

import static org.mockito.ArgumentMatchers.any;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.web.OAuth2ResourceServerWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(
        controllers = EventController.class,
        excludeAutoConfiguration =
                OAuth2ResourceServerWebSecurityAutoConfiguration.class
)
@AutoConfigureMockMvc(addFilters = false)
class EventControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EventService eventService;

    @Test
void getEvents_shouldReturn200WithEvents() throws Exception {

    // Create fake event responses returned by the mocked service
    EventResponse event1 = new EventResponse();
    event1.setId(1L);
    event1.setTitle("Chennai Music Fest");

    EventResponse event2 = new EventResponse();
    event2.setId(2L);
    event2.setTitle("Tech Conference");

    // Tell Mockito what EventService should return
    when(eventService.getAllEvents())
            .thenReturn(List.of(event1, event2));

    // Simulate GET /events
    mockMvc.perform(
            get("/events")
    )

    // Verify HTTP status
    .andExpect(status().isOk())

    // Verify JSON response
    .andExpect(jsonPath("$[0].id").value(1))
    .andExpect(jsonPath("$[0].title").value("Chennai Music Fest"))
    .andExpect(jsonPath("$[1].id").value(2))
    .andExpect(jsonPath("$[1].title").value("Tech Conference"));
}
@Test
void getEventById_shouldReturn200WithEvent() throws Exception {

    // Create the fake response returned by the mocked service
    EventResponse response = new EventResponse();
    response.setId(1L);
    response.setTitle("Chennai Music Fest");

    // Tell Mockito what to return for event ID 1
    when(eventService.getEventById(1L))
            .thenReturn(response);

    // Simulate GET /events/1
    mockMvc.perform(
            get("/events/1")
    )

    // Verify HTTP status
    .andExpect(status().isOk())

    // Verify response body
    .andExpect(jsonPath("$.id").value(1))
    .andExpect(jsonPath("$.title").value("Chennai Music Fest"));
}
@Test
void createEvent_shouldReturn201_whenRequestIsValid()
        throws Exception {

    // Create the response returned by the mocked service
    EventResponse response = new EventResponse();
    response.setId(1L);
    response.setTitle("Chennai Music Fest");

    // Tell Mockito what the service should return
    when(eventService.createEvent(any(EventCreateRequest.class)))
            .thenReturn(response);

    // Simulate POST /events with a valid request
    mockMvc.perform(
            post("/events")
                    .contentType(APPLICATION_JSON)
                    .content("""
                            {
                                "title": "Chennai Music Fest",
                                "description": "Live music event",
                                "location": "Chennai",
                                "eventDate": "2030-12-20T18:00:00",
                                "totalTickets": 500,
                                "ticketPrice": 500
                            }
                            """)
    )

    // Verify HTTP 201 Created
    .andExpect(status().isCreated())

    // Verify response JSON
    .andExpect(jsonPath("$.id").value(1))
    .andExpect(jsonPath("$.title").value("Chennai Music Fest"));
}

@Test
void createEvent_shouldReturn400_whenRequestIsInvalid()
        throws Exception {

    // Send an invalid request: blank title, blank location,
    // past event date, and invalid ticket count
    mockMvc.perform(
            post("/events")
                    .contentType(APPLICATION_JSON)
                    .content("""
                            {
                                "title": "",
                                "description": "Invalid event",
                                "location": "",
                                "eventDate": "2020-01-01T18:00:00",
                                "totalTickets": 0
                            }
                            """)
    )

    // Validation should reject the request
    .andExpect(status().isBadRequest())

    // Verify our GlobalExceptionHandler response
    .andExpect(jsonPath("$.status").value(400))
    .andExpect(jsonPath("$.message").value("Validation failed"))

    // Verify validation errors exist
    .andExpect(jsonPath("$.errors.title").exists())
    .andExpect(jsonPath("$.errors.location").exists())
    .andExpect(jsonPath("$.errors.eventDate").exists())
    .andExpect(jsonPath("$.errors.totalTickets").exists())
    .andExpect(jsonPath("$.errors.ticketPrice").exists());
}
@Test
void updateEvent_shouldReturn200_whenRequestIsValid()
        throws Exception {

    // Create the response returned by the mocked service
    EventResponse response = new EventResponse();
    response.setId(1L);
    response.setTitle("Updated Music Fest");

    // Tell Mockito what the service should return
    when(eventService.updateEvent(
            any(Long.class),
            any(EventUpdateRequest.class)
    )).thenReturn(response);

    // Simulate PUT /events/1
    mockMvc.perform(
            put("/events/1")
                    .contentType(APPLICATION_JSON)
                    .content("""
                            {
                                "title": "Updated Music Fest",
                                "description": "Updated event",
                                "location": "Chennai",
                                "eventDate": "2030-12-20T18:00:00",
                                "totalTickets": 600,
                                "ticketPrice": 500
                            }
                            """)
    )

    // Print request and response details for debugging
    .andDo(print())

    // Verify HTTP status
    .andExpect(status().isOk())

    // Verify response body
    .andExpect(jsonPath("$.id").value(1))
    .andExpect(jsonPath("$.title").value("Updated Music Fest"));
}
@Test
void deleteEvent_shouldReturn204() throws Exception {

    // Tell Mockito that deleting event 1 completes successfully
    doNothing().when(eventService).deleteEvent(1L);

    // Simulate DELETE /events/1
    mockMvc.perform(
            delete("/events/1")
    )

    // @ResponseStatus(NO_CONTENT) should produce 204
    .andExpect(status().isNoContent());
}
}