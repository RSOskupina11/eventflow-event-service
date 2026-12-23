package com.eventflow.event.service;

import com.eventflow.event.config.EventSettings;
import com.eventflow.event.domain.EventEntity;
import com.eventflow.event.domain.EventStatus;
import com.eventflow.event.repository.EventRepository;
import com.eventflow.event.web.dto.*;
import com.eventflow.event.web.error.EventCreationDisabledException;
import com.eventflow.event.web.error.EventNotFoundException;
import com.eventflow.event.web.error.EventQuotaExceededException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Service
public class EventService {

  private static final Logger log = LoggerFactory.getLogger(EventService.class);
  private static final int MAX_BATCH_IDS = 50;

  private final EventRepository eventRepository;
  private final EventMapper eventMapper;
  private final EventSettings eventSettings;

  public EventService(
    EventRepository eventRepository,
    EventMapper eventMapper,
    EventSettings eventSettings
  ) {
    this.eventRepository = eventRepository;
    this.eventMapper = eventMapper;
    this.eventSettings = eventSettings;
  }

  @Transactional
  public EventResponse createEvent(UUID organizerId, CreateEventRequest request) {
    var settings = eventSettings.snapshot();
    if (!settings.creationEnabled()) {
      throw new EventCreationDisabledException();
    }
    int maxAllowed = settings.maxEventsPerOrganizer();
    long currentActiveCount = eventRepository.countByOrganizerIdAndStatus(organizerId, EventStatus.ACTIVE);
    if (currentActiveCount >= maxAllowed) {
      throw new EventQuotaExceededException(maxAllowed);
    }

    EventEntity entity = new EventEntity(
      UUID.randomUUID(),
      organizerId,
      request.name().trim(),
      normalizeOptionalText(request.description()),
      request.location().trim(),
      request.eventDateTime()
    );
    EventEntity saved = eventRepository.save(entity);
    log.info("Created event id={} for organizerId={}", saved.getId(), organizerId);
    return eventMapper.toResponse(saved);
  }

  @Transactional(readOnly = true)
  public EventResponse getEvent(UUID organizerId, UUID eventId) {
    EventEntity entity = requireOwnedEvent(eventId, organizerId);
    return eventMapper.toResponse(entity);
  }

  @Transactional(readOnly = true)
  public PageResponse<EventResponse> listEvents(
    UUID organizerId,
    EventStatus status,
    Integer page,
    Integer size
  ) {
    int safePage = page == null ? 0 : Math.max(0, page);
    var settings = eventSettings.snapshot();
    int requestedSize = size == null ? settings.defaultPageSize() : size;
    if (requestedSize < 1) {
      throw new IllegalArgumentException("Page size must be at least 1");
    }
    int boundedSize = Math.min(requestedSize, settings.maxPageSize());

    Pageable pageable = PageRequest.of(
      safePage,
      boundedSize,
      Sort.by(Sort.Order.desc("eventDateTime"), Sort.Order.desc("createdAt"))
    );

    Page<EventEntity> result = status == null
      ? eventRepository.findAllByOrganizerId(organizerId, pageable)
      : eventRepository.findAllByOrganizerIdAndStatus(organizerId, status, pageable);

    return PageResponse.from(result.map(eventMapper::toResponse));
  }

  @Transactional
  public EventResponse replaceEvent(UUID organizerId, UUID eventId, CreateEventRequest request) {
    EventEntity entity = requireOwnedEvent(eventId, organizerId);
    entity.setName(request.name().trim());
    entity.setDescription(normalizeOptionalText(request.description()));
    entity.setLocation(request.location().trim());
    entity.setEventDateTime(request.eventDateTime());
    EventEntity saved = eventRepository.save(entity);
    log.info("Replaced event id={} for organizerId={}", saved.getId(), organizerId);
    return eventMapper.toResponse(saved);
  }

  @Transactional
  public EventResponse updateEvent(UUID organizerId, UUID eventId, UpdateEventRequest request) {
    EventEntity entity = requireOwnedEvent(eventId, organizerId);

    if (request.name() != null) {
      if (request.name().isBlank()) {
        throw new IllegalArgumentException("Event name must not be blank");
      }
      entity.setName(request.name().trim());
    }
    if (request.description() != null) {
      entity.setDescription(normalizeOptionalText(request.description()));
    }
    if (request.location() != null) {
      if (request.location().isBlank()) {
        throw new IllegalArgumentException("Event location must not be blank");
      }
      entity.setLocation(request.location().trim());
    }
    if (request.eventDateTime() != null) {
      entity.setEventDateTime(request.eventDateTime());
    }

    EventEntity saved = eventRepository.save(entity);
    log.info("Updated event id={} for organizerId={}", saved.getId(), organizerId);
    return eventMapper.toResponse(saved);
  }

  @Transactional
  public EventResponse cancelEvent(UUID organizerId, UUID eventId) {
    EventEntity entity = requireOwnedEvent(eventId, organizerId);
    entity.setStatus(EventStatus.CANCELLED);
    EventEntity saved = eventRepository.save(entity);
    log.info("Cancelled event id={} for organizerId={}", saved.getId(), organizerId);
    return eventMapper.toResponse(saved);
  }

  @Transactional
  public void deleteEvent(UUID organizerId, UUID eventId) {
    EventEntity entity = requireOwnedEvent(eventId, organizerId);
    eventRepository.delete(entity);
    log.info("Deleted event id={} for organizerId={}", eventId, organizerId);
  }

  @Transactional(readOnly = true)
  public EventOwnershipResponse verifyOwnership(UUID organizerId, UUID eventId) {
    EventEntity entity = requireOwnedEvent(eventId, organizerId);
    return eventMapper.toOwnershipResponse(entity);
  }

  @Transactional(readOnly = true)
  public List<EventOwnershipResponse> getOwnedEventsByIds(UUID organizerId, Collection<UUID> ids) {
    if (ids == null || ids.isEmpty()) {
      return List.of();
    }
    if (ids.size() > MAX_BATCH_IDS) {
      throw new IllegalArgumentException("At most " + MAX_BATCH_IDS + " event IDs may be requested at once");
    }
    return eventRepository.findAllByIdInAndOrganizerId(ids, organizerId)
      .stream()
      .map(eventMapper::toOwnershipResponse)
      .toList();
  }

  private EventEntity requireOwnedEvent(UUID eventId, UUID organizerId) {
    return eventRepository.findByIdAndOrganizerId(eventId, organizerId)
      .orElseThrow(() -> new EventNotFoundException(eventId));
  }

  private String normalizeOptionalText(String text) {
    if (text == null) {
      return null;
    }
    String trimmed = text.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }
}
