package com.vignesh.eventticketingsystem.service;
// Use the application's booking-specific exception
import com.vignesh.eventticketingsystem.exception.BookingException;
import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.entity.Seat;
import com.vignesh.eventticketingsystem.entity.SeatStatus;
import com.vignesh.eventticketingsystem.repository.SeatRepository;


import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.transaction.annotation.Transactional;

@Service
public class SeatService {

    private final SeatRepository seatRepository;

    public SeatService(SeatRepository seatRepository) {
        this.seatRepository = seatRepository;
    }

    public void createSeatsForEvent(Event event) {

        // Store all generated seats before saving them together
        List<Seat> seats = new ArrayList<>();

        // Generate only as many seats as the event can sell
        int totalTickets = event.getTotalTickets();

        // Generate rows starting from A, with a maximum of 50 seats per row
        for (char row = 'A'; seats.size() < totalTickets; row++) {

            // Generate up to 50 seats in the current row
            for (int number = 1; number <= 50 && seats.size() < totalTickets; number++) {

                Seat seat = new Seat();

                // Associate the seat with this event
                seat.setEvent(event);

                // Create seat number such as A1, A2, B1
                seat.setSeatNumber(row + String.valueOf(number));

                // Every new seat starts as available
                seat.setStatus(SeatStatus.AVAILABLE);

                seats.add(seat);
            }
        }

        // Save all generated seats in one repository operation
        seatRepository.saveAll(seats);
    }

    @Transactional
public void holdSeat(Long eventId, String seatNumber, Booking booking) {

    // Lock the seat row before checking its availability
    Seat seat = seatRepository.findByEventIdAndSeatNumber(eventId, seatNumber)
            .orElseThrow(() ->
                    new BookingException("Seat not found: " + seatNumber));

    // Reject seats that are already held or booked
    if (seat.getStatus() != SeatStatus.AVAILABLE) {
        throw new BookingException("Seat is not available: " + seatNumber);
    }

    // Temporarily hold the seat for this booking
    seat.setStatus(SeatStatus.HELD);
    seat.setBooking(booking);

    // Persist the seat state
    seatRepository.save(seat);
}

    public void bookSeats(Booking booking) {

        // Find all seats currently linked to this booking
        List<Seat> seats =
                seatRepository.findByBookingId(booking.getId());

        // Change every seat from HELD to BOOKED
        for (Seat seat : seats) {
            seat.setStatus(SeatStatus.BOOKED);
        }

        // Save all updated seats
        seatRepository.saveAll(seats);
    }

    
@Transactional
public void updateSeats(
        Booking booking,
        List<String> newSeats) {

    // Step 1: Lock all seats currently assigned to this booking
    List<Seat> currentSeats =
            seatRepository.findByBookingId(booking.getId());

    // Step 2: Fetch and lock all requested seats
    List<Seat> requestedSeats = new ArrayList<>();

    for (String seatNumber : newSeats) {

        Seat seat = seatRepository.findByEventIdAndSeatNumber(
                booking.getEvent().getId(),
                seatNumber
        ).orElseThrow(() ->
                new BookingException(
                        "Seat not found: " + seatNumber));

        // Reject seats belonging to another booking
        if (seat.getBooking() != null &&
                !seat.getBooking().getId().equals(booking.getId())) {

            throw new BookingException(
                    "Seat is already booked: " + seatNumber);
        }

        // Reject unavailable seats not owned by this booking
        if (seat.getStatus() != SeatStatus.AVAILABLE &&
                (seat.getBooking() == null ||
                !seat.getBooking().getId().equals(booking.getId()))) {

            throw new BookingException(
                    "Seat is not available: " + seatNumber);
        }

        requestedSeats.add(seat);
    }

    // Step 3: Release old seats that are no longer selected
    for (Seat seat : currentSeats) {

        if (!newSeats.contains(seat.getSeatNumber())) {
            seat.setStatus(SeatStatus.AVAILABLE);
            seat.setBooking(null);
        }
    }

    // Step 4: Assign all requested seats to this booking
    for (Seat seat : requestedSeats) {
        seat.setStatus(SeatStatus.BOOKED);
        seat.setBooking(booking);
    }

    // Step 5: Persist the seat changes
    seatRepository.saveAll(currentSeats);
    seatRepository.saveAll(requestedSeats);
}


    public void releaseSeats(Booking booking) {

        // Find all seats associated with this booking
        List<Seat> seats =
                seatRepository.findByBookingId(booking.getId());

        // Make every seat available again
        for (Seat seat : seats) {

            // Change the seat back to available
            seat.setStatus(SeatStatus.AVAILABLE);

            // Remove the booking from the seat
            seat.setBooking(null);
        }

        // Save the released seats
        seatRepository.saveAll(seats);
    }


@Transactional
public void adjustSeatCapacity(Event event, int ticketDifference) {

    // No seat changes are needed when capacity remains the same
    if (ticketDifference == 0) {
        return;
    }

    // Increase capacity by generating only the additional seats
    if (ticketDifference > 0) {

        // Find the latest existing seat for this event
        Seat latestSeat = seatRepository
                .findTopByEventIdOrderByIdDesc(event.getId())
                .orElse(null);

        // Determine the next seat number
        int nextSeatIndex = 0;

        if (latestSeat != null) {
            String seatNumber = latestSeat.getSeatNumber();

            char row = seatNumber.charAt(0);
            int number = Integer.parseInt(seatNumber.substring(1));

            nextSeatIndex = ((row - 'A') * 50) + number;
        }

        List<Seat> newSeats = new ArrayList<>();

        // Generate only the additional seats
        for (int i = 0; i < ticketDifference; i++) {

            int seatIndex = nextSeatIndex + i;

            Seat seat = new Seat();

            // Associate the seat with this event
            seat.setEvent(event);

            // Generate the next unique seat number
            char row = (char) ('A' + (seatIndex / 50));
            int number = (seatIndex % 50) + 1;

            seat.setSeatNumber(row + String.valueOf(number));

            // New seats are available by default
            seat.setStatus(SeatStatus.AVAILABLE);

            newSeats.add(seat);
        }

        // Save all additional seats together
        seatRepository.saveAll(newSeats);

    } else {

        // Calculate how many seats must be removed
        int seatsToRemove = Math.abs(ticketDifference);

        // Retrieve available seats, newest first, with write locks
        List<Seat> availableSeats =
                seatRepository.findByEventIdAndStatusOrderByIdDesc(
                        event.getId(),
                        SeatStatus.AVAILABLE
                );

        // Do not remove seats that are held or booked
        if (availableSeats.size() < seatsToRemove) {
            throw new IllegalArgumentException(
                    "Cannot reduce capacity: not enough available seats"
            );
        }

        // Select only the required number of available seats
        List<Seat> seatsToDelete =
                availableSeats.subList(0, seatsToRemove);

        // Delete the selected seats
        seatRepository.deleteAll(seatsToDelete);
    }
}


}
