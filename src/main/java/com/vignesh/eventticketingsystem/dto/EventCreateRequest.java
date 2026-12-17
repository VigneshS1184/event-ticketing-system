package com.vignesh.eventticketingsystem.dto;

import java.time.LocalDateTime;
import java.math.BigDecimal;

import lombok.Getter;
import lombok.Setter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;

@Getter
@Setter
public class EventCreateRequest {

    @NotBlank
    private String title;

    private String description;

    @NotBlank
    private String location;

    @Future
    private LocalDateTime eventDate;

    @NotNull
    @Positive
    private Integer totalTickets;

    @NotNull
    @Positive
    private BigDecimal ticketPrice;
}