package com.eventflow.event.web;

import com.eventflow.event.security.CurrentOrganizerProvider;
import com.eventflow.event.service.EventService;
import com.eventflow.event.web.dto.EventOwnershipResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Guest Service uses the single-event ownership check. The batch lookup is also internal.
 * Validates the forwarded caller JWT and allows callers holding guest or event scopes
 * to verify organizer ownership without requiring events:read on guest-only tokens.
 * Not exposed publicly through API Gateway / Envoy or Swagger (/api/**).
 */
@RestController
@RequestMapping("/internal/events")
public class InternalEventController {

  private final EventService eventService;
  private final CurrentOrganizerProvider organizerProvider;

  public InternalEventController(EventService eventService, CurrentOrganizerProvider organizerProvider) {
    this.eventService = eventService;
    this.organizerProvider = organizerProvider;
  }

  @GetMapping("/{eventId}/ownership")
  @PreAuthorize("hasAnyAuthority('SCOPE_events:read', 'SCOPE_guests:read', 'SCOPE_guests:write')")
  public ResponseEntity<EventOwnershipResponse> verifyOwnership(
    Authentication authentication,
    @PathVariable UUID eventId
  ) {
    UUID organizerId = organizerProvider.requireOrganizerId(authentication);
    return ResponseEntity.ok(eventService.verifyOwnership(organizerId, eventId));
  }

  @GetMapping
  @PreAuthorize("hasAnyAuthority('SCOPE_events:read', 'SCOPE_guests:read', 'SCOPE_guests:write')")
  public ResponseEntity<List<EventOwnershipResponse>> getOwnedEventsBatch(
    Authentication authentication,
    @RequestParam List<UUID> ids
  ) {
    UUID organizerId = organizerProvider.requireOrganizerId(authentication);
    return ResponseEntity.ok(eventService.getOwnedEventsByIds(organizerId, ids));
  }
}
