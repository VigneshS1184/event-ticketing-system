package com.vignesh.eventticketingsystem.dto;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.NotNull;


@Getter
@Setter
public class BookingCreateRequest {
    @NotNull
    private Long eventId;

    @NotNull
    @Positive
    private Integer quantity;

    @NotEmpty
    private List<String> selectedSeats;
}