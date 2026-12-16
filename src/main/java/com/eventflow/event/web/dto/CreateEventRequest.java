package com.eventflow.event.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;

@Schema(description = "Request payload to create a new event. Organizer identity is derived exclusively from the JWT subject.")
public record CreateEventRequest(
        @Schema(example = "RSO Cloud Native Conference 2026")
        @NotBlank(message = "Event name must not be blank")
        @Size(max = 200, message = "Event name must be at most 200 characters")
        String name,

        @Schema(example = "Annual university cloud-native engineering showcase")
        @Size(max = 5000, message = "Description must be at most 5000 characters")
        String description,

        @Schema(example = "UL FRI, Večna pot 113, Ljubljana")
        @NotBlank(message = "Event location must not be blank")
        @Size(max = 300, message = "Location must be at most 300 characters")
        String location,

        @Schema(example = "2026-12-20T10:00:00Z")
        @NotNull(message = "Event date and time must not be null")
        OffsetDateTime eventDateTime
) {
}
