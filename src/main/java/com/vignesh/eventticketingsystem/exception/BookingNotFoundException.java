package com.vignesh.eventticketingsystem.exception;

// Used when the requested booking does not exist
public class BookingNotFoundException extends RuntimeException {

    public BookingNotFoundException(String message) {
        super(message);
    }
}