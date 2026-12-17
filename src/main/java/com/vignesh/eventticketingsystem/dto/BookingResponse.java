package com.vignesh.eventticketingsystem.dto;

import com.vignesh.eventticketingsystem.entity.BookingStatus;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class BookingResponse {

    private Long id;
    private Long eventId;
    private Integer quantity;
    private List<String> selectedSeats;
    private BookingStatus status;

    // Razorpay checkout details
    private PaymentOrderResponse payment;
}