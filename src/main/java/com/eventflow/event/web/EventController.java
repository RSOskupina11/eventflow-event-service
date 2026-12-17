package com.eventflow.event.web;

import com.eventflow.event.domain.EventStatus;
import com.eventflow.event.security.CurrentOrganizerProvider;
import com.eventflow.event.service.EventService;
import com.eventflow.event.web.dto.CreateEventRequest;
import com.eventflow.event.web.dto.EventResponse;
import com.eventflow.event.web.dto.PageResponse;
import com.eventflow.event.web.dto.UpdateEventRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/events")
@Tag(name = "Events", description = "Organizer-scoped event lifecycle management")
public class EventController {

    private final EventService eventService;
    private final CurrentOrganizerProvider organizerProvider;

    public EventController(EventService eventService, CurrentOrganizerProvider organizerProvider) {
        this.eventService = eventService;
        this.organizerProvider = organizerProvider;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('SCOPE_events:write')")
    @Operation(summary = "Create a new event", description = "Associates the new event with the authenticated organizer from JWT sub.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Event created"),
            @ApiResponse(responseCode = "400", description = "Invalid payload"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Missing events:write scope"),
            @ApiResponse(responseCode = "422", description = "Organizer event quota exceeded"),
            @ApiResponse(responseCode = "503", description = "Event creation temporarily disabled")
    })
    public ResponseEntity<EventResponse> createEvent(
            Authentication authentication,
            @Valid @RequestBody CreateEventRequest request
    ) {
        UUID organizerId = organizerProvider.requireOrganizerId(authentication);
        EventResponse created = eventService.createEvent(organizerId, request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('SCOPE_events:read')")
    @Operation(summary = "List authenticated organizer's events", description = "Returns a paginated list of events owned exclusively by the caller.")
    public ResponseEntity<PageResponse<EventResponse>> listEvents(
            Authentication authentication,
            @RequestParam(required = false) EventStatus status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size
    ) {
        UUID organizerId = organizerProvider.requireOrganizerId(authentication);
        return ResponseEntity.ok(eventService.listEvents(organizerId, status, page, size));
    }

    @GetMapping("/{eventId}")
    @PreAuthorize("hasAuthority('SCOPE_events:read')")
    @Operation(summary = "Retrieve an event by ID", description = "Returns the event if owned by the authenticated organizer; otherwise 404.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Event found"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid JWT"),
            @ApiResponse(responseCode = "403", description = "Missing events:read scope"),
            @ApiResponse(responseCode = "404", description = "Event not found or not owned by caller")
    })
    public ResponseEntity<EventResponse> getEvent(
            Authentication authentication,
            @PathVariable UUID eventId
    ) {
        UUID organizerId = organizerProvider.requireOrganizerId(authentication);
        return ResponseEntity.ok(eventService.getEvent(organizerId, eventId));
    }

    @PutMapping("/{eventId}")
    @PreAuthorize("hasAuthority('SCOPE_events:write')")
    @Operation(summary = "Replace an existing event", description = "Full update of event fields for the owning organizer.")
    public ResponseEntity<EventResponse> replaceEvent(
            Authentication authentication,
            @PathVariable UUID eventId,
            @Valid @RequestBody CreateEventRequest request
    ) {
        UUID organizerId = organizerProvider.requireOrganizerId(authentication);
        return ResponseEntity.ok(eventService.replaceEvent(organizerId, eventId, request));
    }

    @PatchMapping("/{eventId}")
    @PreAuthorize("hasAuthority('SCOPE_events:write')")
    @Operation(summary = "Partially update an existing event")
    public ResponseEntity<EventResponse> updateEvent(
            Authentication authentication,
            @PathVariable UUID eventId,
            @Valid @RequestBody UpdateEventRequest request
    ) {
        UUID organizerId = organizerProvider.requireOrganizerId(authentication);
        return ResponseEntity.ok(eventService.updateEvent(organizerId, eventId, request));
    }

    @PostMapping("/{eventId}/cancel")
    @PreAuthorize("hasAuthority('SCOPE_events:write')")
    @Operation(summary = "Cancel an event", description = "Marks the event status as CANCELLED while retaining event metadata.")
    public ResponseEntity<EventResponse> cancelEvent(
            Authentication authentication,
            @PathVariable UUID eventId
    ) {
        UUID organizerId = organizerProvider.requireOrganizerId(authentication);
        return ResponseEntity.ok(eventService.cancelEvent(organizerId, eventId));
    }

    @DeleteMapping("/{eventId}")
    @PreAuthorize("hasAuthority('SCOPE_events:write')")
    @Operation(summary = "Delete an event", description = "Deletes an event owned by the authenticated organizer.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Event deleted"),
            @ApiResponse(responseCode = "404", description = "Event not found or not owned by caller")
    })
    public ResponseEntity<Void> deleteEvent(
            Authentication authentication,
            @PathVariable UUID eventId
    ) {
        UUID organizerId = organizerProvider.requireOrganizerId(authentication);
        eventService.deleteEvent(organizerId, eventId);
        return ResponseEntity.noContent().build();
    }
}
