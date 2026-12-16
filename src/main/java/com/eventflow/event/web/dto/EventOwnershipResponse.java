package com.eventflow.event.web.dto;

import com.eventflow.event.domain.EventStatus;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Minimal event ownership and metadata contract exposed to peer microservices
 * (Guest Service and Invitation Service).
 */
public record EventOwnershipResponse(
        UUID eventId,
        UUID organizerId,
        String name,
        String location,
        OffsetDateTime eventDateTime,
        EventStatus status,
        boolean ownedByCaller
) {
}
