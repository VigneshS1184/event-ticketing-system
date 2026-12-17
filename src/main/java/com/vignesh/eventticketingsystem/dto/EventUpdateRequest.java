package com.vignesh.eventticketingsystem.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
public class EventUpdateRequest {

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