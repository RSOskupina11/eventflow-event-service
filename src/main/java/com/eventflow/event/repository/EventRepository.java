package com.eventflow.event.repository;

import com.eventflow.event.domain.EventEntity;
import com.eventflow.event.domain.EventStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventRepository extends JpaRepository<EventEntity, UUID> {

    Optional<EventEntity> findByIdAndOrganizerId(UUID id, UUID organizerId);

    Page<EventEntity> findAllByOrganizerId(UUID organizerId, Pageable pageable);

    Page<EventEntity> findAllByOrganizerIdAndStatus(UUID organizerId, EventStatus status, Pageable pageable);

    List<EventEntity> findAllByIdInAndOrganizerId(Collection<UUID> ids, UUID organizerId);

    long countByOrganizerIdAndStatus(UUID organizerId, EventStatus status);
}
