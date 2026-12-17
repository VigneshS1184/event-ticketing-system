
package com.vignesh.eventticketingsystem.dto;

import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
public class EventResponse {

    private Long id;
    private String title;
    private String description;
    private String location;
    private LocalDateTime eventDate;
    private Integer totalTickets;
    private Integer availableTickets;
    private BigDecimal ticketPrice;
}
