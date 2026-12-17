package com.vignesh.eventticketingsystem.service;

import com.vignesh.eventticketingsystem.repository.EventRepository;
import org.springframework.stereotype.Service;

import com.vignesh.eventticketingsystem.dto.EventCreateRequest;
import com.vignesh.eventticketingsystem.dto.EventResponse;
import com.vignesh.eventticketingsystem.dto.EventUpdateRequest;
import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.exception.EventNotFoundException;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
public class EventService {

    private final EventRepository eventRepository;
    private final SeatService seatService;

    public EventService(
                EventRepository eventRepository,
                SeatService seatService) {

        this.eventRepository = eventRepository;
        this.seatService = seatService;
        }

    // POST
@Transactional
public EventResponse createEvent(EventCreateRequest request) {

    Event event = new Event();

    event.setTitle(request.getTitle());
    event.setDescription(request.getDescription());
    event.setLocation(request.getLocation());
    event.setEventDate(request.getEventDate());
    event.setTicketPrice(request.getTicketPrice()); // Set ticket price
    event.setTotalTickets(request.getTotalTickets());
    event.setAvailableTickets(request.getTotalTickets());

    // Save the event first so it has a database ID
    Event savedEvent = eventRepository.save(event);

    // Generate the seats belonging to this event
    seatService.createSeatsForEvent(savedEvent);

    EventResponse response = new EventResponse();

    response.setId(savedEvent.getId());
    response.setTitle(savedEvent.getTitle());
    response.setDescription(savedEvent.getDescription());
    response.setLocation(savedEvent.getLocation());
    response.setEventDate(savedEvent.getEventDate());
    response.setTicketPrice(savedEvent.getTicketPrice()); // Return ticket price
    response.setTotalTickets(savedEvent.getTotalTickets());
    response.setAvailableTickets(savedEvent.getAvailableTickets());

    return response;
}

    // GET
    public List<EventResponse> getAllEvents() {

        return eventRepository.findAll()
                .stream()
                .map(event -> {

                    EventResponse response = new EventResponse();

                    response.setId(event.getId());
                    response.setTitle(event.getTitle());
                    response.setDescription(event.getDescription());
                    response.setLocation(event.getLocation());
                    response.setEventDate(event.getEventDate());
                    response.setTotalTickets(event.getTotalTickets());
                    response.setAvailableTickets(event.getAvailableTickets());

                    return response;
                })
                .toList();
    }

    // GET BY ID
    public EventResponse getEventById(Long id) {

        Event event = eventRepository.findById(id)
                .orElseThrow(() ->
                        new EventNotFoundException(
                                "Event not found with id: " + id
                        ));

        EventResponse response = new EventResponse();

        response.setId(event.getId());
        response.setTitle(event.getTitle());
        response.setDescription(event.getDescription());
        response.setLocation(event.getLocation());
        response.setEventDate(event.getEventDate());
        response.setTicketPrice(event.getTicketPrice());
        response.setTotalTickets(event.getTotalTickets());
        response.setAvailableTickets(event.getAvailableTickets());

        return response;
    }

    // PUT
    
@Transactional
public EventResponse updateEvent(Long id, EventUpdateRequest request) {

    // Lock the event to prevent concurrent booking or capacity updates
    Event event = eventRepository.findByIdWithLock(id)
            .orElseThrow(() ->
                    new EventNotFoundException(
                            "Event not found with id: " + id
                    ));

    // Calculate how many tickets have already been sold or reserved
    int soldTickets =
            event.getTotalTickets() - event.getAvailableTickets();

    // Prevent reducing capacity below sold or reserved tickets
    if (request.getTotalTickets() < soldTickets) {
        throw new IllegalArgumentException(
                "Total tickets cannot be less than already sold tickets"
        );
    }

    // Calculate the change in total capacity
    int ticketDifference =
            request.getTotalTickets() - event.getTotalTickets();

    // Update event information
    event.setTitle(request.getTitle());
    event.setDescription(request.getDescription());
    event.setLocation(request.getLocation());
    event.setEventDate(request.getEventDate());
    event.setTicketPrice(request.getTicketPrice()); // Update ticket price

    // Update total and available ticket counts
    event.setTotalTickets(request.getTotalTickets());
    event.setAvailableTickets(
            event.getAvailableTickets() + ticketDifference
    );

    // Adjust the corresponding seat records
    seatService.adjustSeatCapacity(event, ticketDifference);

    // Save the updated event
    Event updatedEvent = eventRepository.save(event);

    // Build the response
    EventResponse response = new EventResponse();

    response.setId(updatedEvent.getId());
    response.setTitle(updatedEvent.getTitle());
    response.setDescription(updatedEvent.getDescription());
    response.setLocation(updatedEvent.getLocation());
    response.setEventDate(updatedEvent.getEventDate());
    response.setTotalTickets(updatedEvent.getTotalTickets());
    response.setAvailableTickets(updatedEvent.getAvailableTickets());
    response.setTicketPrice(updatedEvent.getTicketPrice());

    return response;
}


    // DELETE
    public void deleteEvent(Long id) {

        Event event = eventRepository.findById(id)
                .orElseThrow(() ->
                        new EventNotFoundException(
                                "Event not found with id: " + id
                        ));

        eventRepository.delete(event);
    }
}