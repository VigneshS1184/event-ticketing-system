package com.vignesh.eventticketingsystem.dto;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Getter
@Setter
public class BookingUpdateRequest {

    @NotNull
    @Positive
    private Integer quantity;

    @NotEmpty
    private List<String> selectedSeats;
}