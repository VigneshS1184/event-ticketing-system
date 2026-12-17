package com.vignesh.eventticketingsystem.exception;

public class EmailAlreadyExistsException extends RuntimeException {
    public EmailAlreadyExistsException(String message) {
    super(message);
}
}
