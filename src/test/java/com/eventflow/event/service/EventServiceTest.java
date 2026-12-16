package com.eventflow.event.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.eventflow.event.config.EventDynamicProperties;
import com.eventflow.event.domain.EventEntity;
import com.eventflow.event.domain.EventStatus;
import com.eventflow.event.repository.EventRepository;
import com.eventflow.event.web.dto.CreateEventRequest;
import com.eventflow.event.web.dto.EventOwnershipResponse;
import com.eventflow.event.web.dto.EventResponse;
import com.eventflow.event.web.dto.PageResponse;
import com.eventflow.event.web.dto.UpdateEventRequest;
import com.eventflow.event.web.error.EventCreationDisabledException;
import com.eventflow.event.web.error.EventNotFoundException;
import com.eventflow.event.web.error.EventQuotaExceededException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class EventServiceTest {

    @Mock
    private EventRepository eventRepository;

    private EventDynamicProperties dynamicProperties;
    private EventService eventService;

    @BeforeEach
    void setUp() {
        dynamicProperties = new EventDynamicProperties();
        eventService = new EventService(eventRepository, new EventMapper(), dynamicProperties);
    }

    @Test
    void createEventPersistsWithOrganizerFromJwtAndTrimsFields() {
        UUID organizerId = UUID.randomUUID();
        OffsetDateTime whenTime = OffsetDateTime.of(2026, 12, 20, 10, 0, 0, 0, ZoneOffset.UTC);
        CreateEventRequest req = new CreateEventRequest("  RSO Demo  ", "  Desc  ", "  FRI Ljubljana ", whenTime);

        when(eventRepository.countByOrganizerIdAndStatus(organizerId, EventStatus.ACTIVE)).thenReturn(0L);
        when(eventRepository.save(any(EventEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        EventResponse response = eventService.createEvent(organizerId, req);

        assertThat(response.organizerId()).isEqualTo(organizerId);
        assertThat(response.name()).isEqualTo("RSO Demo");
        assertThat(response.description()).isEqualTo("Desc");
        assertThat(response.location()).isEqualTo("FRI Ljubljana");
        assertThat(response.status()).isEqualTo(EventStatus.ACTIVE);
    }

    @Test
    void createEventFailsWhenDynamicCreationFlagDisabled() {
        dynamicProperties.setCreationEnabled(false);
        CreateEventRequest req = new CreateEventRequest("Event", null, "Loc", OffsetDateTime.now(ZoneOffset.UTC));

        assertThatThrownBy(() -> eventService.createEvent(UUID.randomUUID(), req))
                .isInstanceOf(EventCreationDisabledException.class);
    }

    @Test
    void createEventFailsWhenOrganizerQuotaExceeded() {
        UUID organizerId = UUID.randomUUID();
        dynamicProperties.setMaxEventsPerOrganizer(2);
        when(eventRepository.countByOrganizerIdAndStatus(organizerId, EventStatus.ACTIVE)).thenReturn(2L);

        CreateEventRequest req = new CreateEventRequest("Event", null, "Loc", OffsetDateTime.now(ZoneOffset.UTC));

        assertThatThrownBy(() -> eventService.createEvent(organizerId, req))
                .isInstanceOf(EventQuotaExceededException.class);
    }

    @Test
    void listEventsCapsPageSizeAtDynamicMaxPageSize() {
        UUID organizerId = UUID.randomUUID();
        dynamicProperties.setMaxPageSize(25);
        when(eventRepository.findAllByOrganizerId(eq(organizerId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        PageResponse<EventResponse> result = eventService.listEvents(organizerId, null, 0, 999);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(eventRepository).findAllByOrganizerId(eq(organizerId), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(25);
        assertThat(result.items()).isEmpty();
    }

    @Test
    void getEventThrowsNotFoundForAnotherOrganizer() {
        UUID eventId = UUID.randomUUID();
        UUID otherOrganizer = UUID.randomUUID();
        when(eventRepository.findByIdAndOrganizerId(eventId, otherOrganizer)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.getEvent(otherOrganizer, eventId))
                .isInstanceOf(EventNotFoundException.class);
    }

    @Test
    void updateEventRejectsBlankName() {
        UUID organizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        EventEntity entity = new EventEntity(eventId, organizerId, "Old", null, "Loc", OffsetDateTime.now(ZoneOffset.UTC));
        when(eventRepository.findByIdAndOrganizerId(eventId, organizerId)).thenReturn(Optional.of(entity));

        assertThatThrownBy(() -> eventService.updateEvent(organizerId, eventId, new UpdateEventRequest("   ", null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cancelEventTransitionsStatusToCancelled() {
        UUID organizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        EventEntity entity = new EventEntity(eventId, organizerId, "Conf", null, "Loc", OffsetDateTime.now(ZoneOffset.UTC));
        when(eventRepository.findByIdAndOrganizerId(eventId, organizerId)).thenReturn(Optional.of(entity));
        when(eventRepository.save(any(EventEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        EventResponse response = eventService.cancelEvent(organizerId, eventId);

        assertThat(response.status()).isEqualTo(EventStatus.CANCELLED);
    }

    @Test
    void verifyOwnershipReturnsSummaryWhenOwned() {
        UUID organizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        EventEntity entity = new EventEntity(eventId, organizerId, "Summit", null, "Hall A", OffsetDateTime.now(ZoneOffset.UTC));
        when(eventRepository.findByIdAndOrganizerId(eventId, organizerId)).thenReturn(Optional.of(entity));

        EventOwnershipResponse ownership = eventService.verifyOwnership(organizerId, eventId);

        assertThat(ownership.ownedByCaller()).isTrue();
        assertThat(ownership.eventId()).isEqualTo(eventId);
        assertThat(ownership.organizerId()).isEqualTo(organizerId);
    }
}
