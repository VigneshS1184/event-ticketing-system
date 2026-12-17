package com.vignesh.eventticketingsystem.exception;

import java.util.Map;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ErrorResponse {

    // HTTP status code returned to the client
    private int status;

    // General error message
    private String message;

    // Field-specific validation errors
    private Map<String, String> errors;

    // Constructor for normal errors
    public ErrorResponse(int status, String message) {
        this.status = status;
        this.message = message;
    }

    // Constructor for validation errors
    public ErrorResponse(
            int status,
            String message,
            Map<String, String> errors) {

        this.status = status;
        this.message = message;
        this.errors = errors;
    }
}