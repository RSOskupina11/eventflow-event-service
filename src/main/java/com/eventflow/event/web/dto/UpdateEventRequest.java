package com.eventflow.event.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;

@Schema(description = "Request payload for partial update (PATCH) of an existing event")
public record UpdateEventRequest(
        @Schema(example = "RSO Cloud Native Summit 2026")
        @Size(min = 1, max = 200, message = "Event name must be between 1 and 200 characters")
        String name,

        @Schema(example = "Updated event agenda and room details")
        @Size(max = 5000, message = "Description must be at most 5000 characters")
        String description,

        @Schema(example = "UL FRI Auditorium, Ljubljana")
        @Size(min = 1, max = 300, message = "Location must be between 1 and 300 characters")
        String location,

        @Schema(example = "2026-12-21T14:00:00Z")
        OffsetDateTime eventDateTime
) {
}
