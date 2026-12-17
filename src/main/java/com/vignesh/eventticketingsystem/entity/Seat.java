package com.vignesh.eventticketingsystem.entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(
        name = "seats",
        uniqueConstraints = {
                @UniqueConstraint(
                        columnNames = {"event_id", "seat_number"}
                )
        }
)
public class Seat {

    @Id
    @GeneratedValue
    private Long id;

    // The event this seat belongs to
    @ManyToOne
    private Event event;

    // Human-readable seat number such as A1, A2, B1
    private String seatNumber;

    // Current state of this seat
    @Enumerated(EnumType.STRING)
    private SeatStatus status;

    // The booking currently holding or owning this seat
    @ManyToOne
    @JoinColumn(name = "booking_id")
    private Booking booking;
}