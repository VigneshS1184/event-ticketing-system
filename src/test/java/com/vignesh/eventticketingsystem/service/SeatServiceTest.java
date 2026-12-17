package com.vignesh.eventticketingsystem.service;
import java.util.Optional;
import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.entity.Seat;
import com.vignesh.eventticketingsystem.entity.SeatStatus;
import com.vignesh.eventticketingsystem.repository.SeatRepository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SeatServiceTest {

    @Mock
    private SeatRepository seatRepository;

    @InjectMocks
    private SeatService seatService;

    @Test
void createSeatsForEvent_shouldCreate100AvailableSeats() {

    // Create an event with a capacity of 100 tickets
    Event event = new Event();
    event.setId(1L);
    event.setTotalTickets(100);

    // Generate seats
    seatService.createSeatsForEvent(event);

    // Capture the list passed to saveAll()
    ArgumentCaptor<List<Seat>> captor =
            ArgumentCaptor.forClass(List.class);

    verify(seatRepository).saveAll(captor.capture());

    List<Seat> seats = captor.getValue();

    // Verify exactly 100 seats were generated
    assertEquals(100, seats.size());

    // Verify every seat belongs to the event
    assertTrue(
            seats.stream()
                    .allMatch(seat -> seat.getEvent() == event)
    );

    // Verify every seat starts as AVAILABLE
    assertTrue(
            seats.stream()
                    .allMatch(
                            seat -> seat.getStatus() == SeatStatus.AVAILABLE
                    )
    );

    // Verify the first and last generated seat
    assertEquals("A1", seats.get(0).getSeatNumber());
    assertEquals("A50", seats.get(49).getSeatNumber());
    assertEquals("B1", seats.get(50).getSeatNumber());
    assertEquals("B50", seats.get(99).getSeatNumber());
}
    @Test
void holdSeat_shouldHoldAvailableSeat() {

    Event event = new Event();
    event.setId(252L);

    Booking booking = new Booking();

    Seat seat = new Seat();
    seat.setEvent(event);
    seat.setSeatNumber("A1");
    seat.setStatus(SeatStatus.AVAILABLE);

    when(seatRepository.findByEventIdAndSeatNumber(252L, "A1"))
            .thenReturn(Optional.of(seat));

    seatService.holdSeat(252L, "A1", booking);

    assertEquals(SeatStatus.HELD, seat.getStatus());
    assertEquals(booking, seat.getBooking());

    verify(seatRepository).save(seat);
}
@Test
void holdSeat_shouldRejectUnavailableSeat() {

    Seat seat = new Seat();
    seat.setSeatNumber("A1");
    seat.setStatus(SeatStatus.HELD);

    when(seatRepository.findByEventIdAndSeatNumber(252L, "A1"))
            .thenReturn(Optional.of(seat));

    assertThrows(
            RuntimeException.class,
            () -> seatService.holdSeat(252L, "A1", new Booking())
    );

    verify(seatRepository, never()).save(seat);
}
@Test
void bookSeats_shouldMarkSeatsAsBooked() {

    // Create the booking whose seats we want to confirm
    Booking booking = new Booking();
    booking.setId(200L);

    // Create seats currently held by this booking
    Seat seat1 = new Seat();
    seat1.setSeatNumber("A1");
    seat1.setStatus(SeatStatus.HELD);
    seat1.setBooking(booking);

    Seat seat2 = new Seat();
    seat2.setSeatNumber("A2");
    seat2.setStatus(SeatStatus.HELD);
    seat2.setBooking(booking);

    // Return these seats when the service searches by booking ID
    when(seatRepository.findByBookingId(200L))
            .thenReturn(List.of(seat1, seat2));

    // Execute the method
    seatService.bookSeats(booking);

    // Both seats should now be BOOKED
    assertEquals(SeatStatus.BOOKED, seat1.getStatus());
    assertEquals(SeatStatus.BOOKED, seat2.getStatus());

    // Verify that the updated seats were saved
    verify(seatRepository).saveAll(List.of(seat1, seat2));
}

@Test
void updateSeats_shouldReleaseOldSeatAndBookNewSeat() {

    // Create the booking being updated
    Booking booking = new Booking();
    booking.setId(200L);

    // Create the event associated with this booking
    Event event = new Event();
    event.setId(252L);
    booking.setEvent(event);

    // A1 and A2 are currently booked by this booking
    Seat seat1 = new Seat();
    seat1.setSeatNumber("A1");
    seat1.setStatus(SeatStatus.BOOKED);
    seat1.setBooking(booking);

    Seat seat2 = new Seat();
    seat2.setSeatNumber("A2");
    seat2.setStatus(SeatStatus.BOOKED);
    seat2.setBooking(booking);

    // A3 is the new seat we want to add
    Seat seat3 = new Seat();
    seat3.setSeatNumber("A3");
    seat3.setStatus(SeatStatus.AVAILABLE);

    // Return the booking's current seats
    when(seatRepository.findByBookingId(200L))
            .thenReturn(List.of(seat1, seat2));

    // Return the seats requested by the updated booking
    when(seatRepository.findByEventIdAndSeatNumber(252L, "A1"))
            .thenReturn(Optional.of(seat1));

    when(seatRepository.findByEventIdAndSeatNumber(252L, "A3"))
            .thenReturn(Optional.of(seat3));

    // Update A1,A2 to A1,A3
    seatService.updateSeats(
            booking,
            List.of("A1", "A3")
    );

    // A1 should remain booked
    assertEquals(SeatStatus.BOOKED, seat1.getStatus());
    assertEquals(booking, seat1.getBooking());

    // A2 was removed, so it should become available
    assertEquals(SeatStatus.AVAILABLE, seat2.getStatus());
    assertEquals(null, seat2.getBooking());

    // A3 was newly selected, so it should become booked
    assertEquals(SeatStatus.BOOKED, seat3.getStatus());
    assertEquals(booking, seat3.getBooking());

    // Verify that the original seats were saved
verify(seatRepository).saveAll(
        List.of(seat1, seat2)
);

// Verify that the newly requested seats were saved
verify(seatRepository).saveAll(
        List.of(seat1, seat3)
);
}
@Test
void updateSeats_shouldReleaseRemovedSeat() {

    // Create the booking being updated
    Booking booking = new Booking();
    booking.setId(200L);

    // Create the event associated with this booking
    Event event = new Event();
    event.setId(252L);
    booking.setEvent(event);

    // A1 and A2 are currently booked
    Seat seat1 = new Seat();
    seat1.setSeatNumber("A1");
    seat1.setStatus(SeatStatus.BOOKED);
    seat1.setBooking(booking);

    Seat seat2 = new Seat();
    seat2.setSeatNumber("A2");
    seat2.setStatus(SeatStatus.BOOKED);
    seat2.setBooking(booking);

    // Return the current seats
    when(seatRepository.findByBookingId(200L))
            .thenReturn(List.of(seat1, seat2));

    // A1 remains selected
    when(seatRepository.findByEventIdAndSeatNumber(252L, "A1"))
            .thenReturn(Optional.of(seat1));

    // Update A1,A2 to A1
    seatService.updateSeats(
            booking,
            List.of("A1")
    );

    // A1 should remain booked
    assertEquals(SeatStatus.BOOKED, seat1.getStatus());
    assertEquals(booking, seat1.getBooking());

    // A2 should be released
    assertEquals(SeatStatus.AVAILABLE, seat2.getStatus());
    assertEquals(null, seat2.getBooking());

    // Verify the changed seats were saved
    // Verify the original seats were saved
verify(seatRepository).saveAll(
        List.of(seat1, seat2)
);

// Verify the requested seats were saved
verify(seatRepository).saveAll(
        List.of(seat1)
);
}
@Test
void updateSeats_shouldBookNewSeat() {

    // Create the booking being updated
    Booking booking = new Booking();
    booking.setId(200L);

    // Create the event associated with this booking
    Event event = new Event();
    event.setId(252L);
    booking.setEvent(event);

    // A1 and A2 are already booked
    Seat seat1 = new Seat();
    seat1.setSeatNumber("A1");
    seat1.setStatus(SeatStatus.BOOKED);
    seat1.setBooking(booking);

    Seat seat2 = new Seat();
    seat2.setSeatNumber("A2");
    seat2.setStatus(SeatStatus.BOOKED);
    seat2.setBooking(booking);

    // A3 is currently available
    Seat seat3 = new Seat();
    seat3.setSeatNumber("A3");
    seat3.setStatus(SeatStatus.AVAILABLE);

    // Return the booking's current seats
    when(seatRepository.findByBookingId(200L))
            .thenReturn(List.of(seat1, seat2));

    // Return the selected seats
    when(seatRepository.findByEventIdAndSeatNumber(252L, "A1"))
            .thenReturn(Optional.of(seat1));

    when(seatRepository.findByEventIdAndSeatNumber(252L, "A2"))
            .thenReturn(Optional.of(seat2));

    when(seatRepository.findByEventIdAndSeatNumber(252L, "A3"))
            .thenReturn(Optional.of(seat3));

    // Add A3 to the existing A1,A2 selection
    seatService.updateSeats(
            booking,
            List.of("A1", "A2", "A3")
    );

    // Existing seats should remain booked
    assertEquals(SeatStatus.BOOKED, seat1.getStatus());
    assertEquals(SeatStatus.BOOKED, seat2.getStatus());

    // New seat should become booked
    assertEquals(SeatStatus.BOOKED, seat3.getStatus());
    assertEquals(booking, seat3.getBooking());

    // Verify the original seats were saved
verify(seatRepository).saveAll(
        List.of(seat1, seat2)
);

// Verify the requested seats were saved
verify(seatRepository).saveAll(
        List.of(seat1, seat2, seat3)
);
}
@Test
void updateSeats_shouldRejectSeatOwnedByAnotherBooking() {

    // Create the current booking
    Booking booking = new Booking();
    booking.setId(200L);

    // Create the event
    Event event = new Event();
    event.setId(252L);
    booking.setEvent(event);

    // Current booking owns A1
    Seat seat1 = new Seat();
    seat1.setSeatNumber("A1");
    seat1.setStatus(SeatStatus.BOOKED);
    seat1.setBooking(booking);

    // Another booking owns A3
    Booking anotherBooking = new Booking();
    anotherBooking.setId(201L);

    Seat seat3 = new Seat();
    seat3.setSeatNumber("A3");
    seat3.setStatus(SeatStatus.BOOKED);
    seat3.setBooking(anotherBooking);

    // Return the current booking's seats
    when(seatRepository.findByBookingId(200L))
            .thenReturn(List.of(seat1));

    // Return A1
    when(seatRepository.findByEventIdAndSeatNumber(252L, "A1"))
            .thenReturn(Optional.of(seat1));

    // Return A3, which belongs to another booking
    when(seatRepository.findByEventIdAndSeatNumber(252L, "A3"))
            .thenReturn(Optional.of(seat3));

    // Trying to select A3 should fail
    assertThrows(
            RuntimeException.class,
            () -> seatService.updateSeats(
                    booking,
                    List.of("A1", "A3")
            )
    );

    // A3 must still belong to the other booking
    assertEquals(anotherBooking, seat3.getBooking());
    assertEquals(SeatStatus.BOOKED, seat3.getStatus());

    // Nothing should be saved after the conflict
    verify(seatRepository, never()).saveAll(anyList());
}
@Test
void releaseSeats_shouldMakeSeatsAvailable() {

    // Create the booking whose seats should be released
    Booking booking = new Booking();
    booking.setId(200L);

    // Create seats currently held by this booking
    Seat seat1 = new Seat();
    seat1.setSeatNumber("A1");
    seat1.setStatus(SeatStatus.HELD);
    seat1.setBooking(booking);

    Seat seat2 = new Seat();
    seat2.setSeatNumber("A2");
    seat2.setStatus(SeatStatus.HELD);
    seat2.setBooking(booking);

    // Return these seats when searching by booking ID
    when(seatRepository.findByBookingId(200L))
            .thenReturn(List.of(seat1, seat2));

    // Execute the release operation
    seatService.releaseSeats(booking);

    // Both seats should become available
    assertEquals(SeatStatus.AVAILABLE, seat1.getStatus());
    assertEquals(SeatStatus.AVAILABLE, seat2.getStatus());

    // The seats should no longer belong to the booking
    assertEquals(null, seat1.getBooking());
    assertEquals(null, seat2.getBooking());

    // Verify that the updated seats were saved
    verify(seatRepository).saveAll(List.of(seat1, seat2));
}
}