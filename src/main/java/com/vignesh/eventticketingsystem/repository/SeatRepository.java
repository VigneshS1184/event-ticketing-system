
package com.vignesh.eventticketingsystem.repository;

import com.vignesh.eventticketingsystem.entity.Seat;
import com.vignesh.eventticketingsystem.entity.SeatStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

public interface SeatRepository extends JpaRepository<Seat, Long> {

    // Lock the requested seat while checking and modifying it
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Seat> findByEventIdAndSeatNumber(
            Long eventId,
            String seatNumber
    );

    // Lock all seats currently assigned to a booking
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Seat> findByBookingId(Long bookingId);

    // Lock available seats, starting with the most recently created
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Seat> findByEventIdAndStatusOrderByIdDesc(
            Long eventId,
            SeatStatus status
    );
    // Find the latest existing seat for an event
    Optional<Seat> findTopByEventIdOrderByIdDesc(Long eventId);
}
