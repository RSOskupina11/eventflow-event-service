package com.eventflow.event.service;

import com.eventflow.event.domain.EventEntity;
import com.eventflow.event.web.dto.EventOwnershipResponse;
import com.eventflow.event.web.dto.EventResponse;
import org.springframework.stereotype.Component;

@Component
public class EventMapper {

    public EventResponse toResponse(EventEntity entity) {
        return new EventResponse(
                entity.getId(),
                entity.getOrganizerId(),
                entity.getName(),
                entity.getDescription(),
                entity.getLocation(),
                entity.getEventDateTime(),
                entity.getStatus(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }

    public EventOwnershipResponse toOwnershipResponse(EventEntity entity) {
        return new EventOwnershipResponse(
                entity.getId(),
                entity.getOrganizerId(),
                entity.getName(),
                entity.getLocation(),
                entity.getEventDateTime(),
                entity.getStatus(),
                true
        );
    }
}
