package com.vignesh.eventticketingsystem.dto;

import com.vignesh.eventticketingsystem.entity.BookingStatus;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
public class BookingDetailsResponse {

    private Long bookingId;

    private Long eventId;
    private String eventTitle;
    private LocalDateTime eventDate;
    private String location;

    private Integer quantity;
    private List<String> selectedSeats;

    private BookingStatus status;
    private LocalDateTime bookingDate;
}