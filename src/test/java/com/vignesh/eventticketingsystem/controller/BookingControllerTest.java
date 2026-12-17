package com.vignesh.eventticketingsystem.controller;

import com.vignesh.eventticketingsystem.dto.BookingResponse;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import com.vignesh.eventticketingsystem.service.BookingService;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.web.OAuth2ResourceServerWebSecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import static org.springframework.http.MediaType.APPLICATION_JSON;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


@WebMvcTest(
        controllers = BookingController.class,
        excludeAutoConfiguration =
                OAuth2ResourceServerWebSecurityAutoConfiguration.class
)
@AutoConfigureMockMvc(addFilters = false)
class BookingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BookingService bookingService;


    @Test
    void createBooking_shouldReturn201_whenRequestIsValid()
            throws Exception {

        // Create the response that the mocked service will return
        BookingResponse response = new BookingResponse();

        response.setId(1L);
        response.setEventId(2L);
        response.setQuantity(2);
        response.setSelectedSeats(
                List.of("A1", "A2")
        );
        response.setStatus(
                BookingStatus.PENDING_PAYMENT
        );


        // Tell Mockito what the service should return
        when(bookingService.createBooking(any()))
                .thenReturn(response);


        // Simulate POST /bookings
        mockMvc.perform(
                post("/bookings")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                    "eventId": 2,
                                    "quantity": 2,
                                    "selectedSeats": ["A1", "A2"]
                                }
                                """)
        )

        // Verify HTTP status
        .andExpect(status().isCreated())

        // Verify response body
        .andExpect(jsonPath("$.id").value(1))
        .andExpect(jsonPath("$.eventId").value(2))
        .andExpect(jsonPath("$.quantity").value(2))
        .andExpect(jsonPath("$.selectedSeats[0]").value("A1"))
        .andExpect(jsonPath("$.selectedSeats[1]").value("A2"))
        .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));
    }
    @Test
void createBooking_shouldReturn400_whenRequestIsInvalid()
        throws Exception {

    // Send an invalid request: quantity is 0 and seats are empty
    mockMvc.perform(
            post("/bookings")
                    .contentType(APPLICATION_JSON)
                    .content("""
                            {
                                "eventId": 2,
                                "quantity": 0,
                                "selectedSeats": []
                            }
                            """)
    )

    // Controller validation should reject the request
    .andExpect(status().isBadRequest())

    // Verify validation error messages
    .andExpect(jsonPath("$.status").value(400))
    .andExpect(jsonPath("$.message").value("Validation failed"))
    .andExpect(jsonPath("$.errors.quantity").exists())
    .andExpect(jsonPath("$.errors.selectedSeats").exists());
}
}