package com.eventflow.event.web.dto;

import com.eventflow.event.domain.EventStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.OffsetDateTime;
import java.util.UUID;

@Schema(description = "Event resource representation")
public record EventResponse(
        UUID id,
        UUID organizerId,
        String name,
        String description,
        String location,
        OffsetDateTime eventDateTime,
        EventStatus status,
        Long version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
