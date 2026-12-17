package com.vignesh.eventticketingsystem.entity;

// Represents the current state of a seat for an event
public enum SeatStatus {

    AVAILABLE,  // Seat can be selected

    HELD,       // Seat is temporarily reserved during payment

    BOOKED      // Seat belongs to a confirmed booking
}