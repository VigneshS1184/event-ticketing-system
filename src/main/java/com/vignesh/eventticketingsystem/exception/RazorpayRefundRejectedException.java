package com.vignesh.eventticketingsystem.exception;

public class RazorpayRefundRejectedException extends RuntimeException {

    private final int statusCode;

    public RazorpayRefundRejectedException(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    public int getStatusCode() {
        return statusCode;
    }
}
