package com.eventflow.event.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.eventflow.event.TestJwtFactory;
import com.eventflow.event.config.SecurityConfig;
import com.eventflow.event.domain.EventStatus;
import com.eventflow.event.security.AudienceValidator;
import com.eventflow.event.security.CurrentOrganizerProvider;
import com.eventflow.event.service.EventService;
import com.eventflow.event.web.dto.EventOwnershipResponse;
import com.eventflow.event.web.dto.EventResponse;
import com.eventflow.event.web.error.EventCreationDisabledException;
import com.eventflow.event.web.error.EventNotFoundException;
import com.eventflow.event.web.error.GlobalExceptionHandler;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {EventController.class, InternalEventController.class})
@Import({
        SecurityConfig.class,
        CurrentOrganizerProvider.class,
        GlobalExceptionHandler.class,
        EventControllerSecurityTest.TestJwtDecoderConfig.class
})
class EventControllerSecurityTest {

    private static final TestJwtFactory JWT_FACTORY = new TestJwtFactory();

    @TestConfiguration
    static class TestJwtDecoderConfig {
        @Bean
        @Primary
        JwtDecoder testJwtDecoder() throws Exception {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(JWT_FACTORY.rsaKey().toRSAPublicKey()).build();
            decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                    new JwtTimestampValidator(),
                    new JwtIssuerValidator(TestJwtFactory.DEFAULT_ISSUER),
                    new AudienceValidator(TestJwtFactory.DEFAULT_AUDIENCE)
            ));
            return decoder;
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EventService eventService;

    @Test
    void rejectsRequestWithoutJwtWith401() throws Exception {
        mockMvc.perform(get("/api/events"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsExpiredJwtWith401() throws Exception {
        String expired = JWT_FACTORY.token(
                UUID.randomUUID().toString(),
                TestJwtFactory.DEFAULT_ISSUER,
                List.of(TestJwtFactory.DEFAULT_AUDIENCE),
                "events:read",
                Instant.now().minusSeconds(300)
        );

        mockMvc.perform(get("/api/events").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsWrongIssuerWith401() throws Exception {
        String wrongIssuer = JWT_FACTORY.token(
                UUID.randomUUID().toString(),
                "https://evil.example",
                List.of(TestJwtFactory.DEFAULT_AUDIENCE),
                "events:read",
                Instant.now().plusSeconds(300)
        );

        mockMvc.perform(get("/api/events").header("Authorization", "Bearer " + wrongIssuer))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsWrongAudienceWith401() throws Exception {
        String wrongAudience = JWT_FACTORY.token(
                UUID.randomUUID().toString(),
                TestJwtFactory.DEFAULT_ISSUER,
                List.of("wrong-api"),
                "events:read",
                Instant.now().plusSeconds(300)
        );

        mockMvc.perform(get("/api/events").header("Authorization", "Bearer " + wrongAudience))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsInsufficientScopeWith403() throws Exception {
        String readOnlyToken = JWT_FACTORY.token(UUID.randomUUID(), "events:read");

        mockMvc.perform(post("/api/events")
                        .header("Authorization", "Bearer " + readOnlyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Hackathon",
                                  "location": "Ljubljana",
                                  "eventDateTime": "2026-12-20T10:00:00Z"
                                }
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void createsEventAndReturnsLocationHeaderWithValidJwt() throws Exception {
        UUID organizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.of(2026, 12, 20, 10, 0, 0, 0, ZoneOffset.UTC);
        when(eventService.createEvent(eq(organizerId), any()))
                .thenReturn(new EventResponse(eventId, organizerId, "Hackathon", null, "Ljubljana", now, EventStatus.ACTIVE, 0L, now, now));

        String token = JWT_FACTORY.token(organizerId, "events:write");

        mockMvc.perform(post("/api/events")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Hackathon",
                                  "location": "Ljubljana",
                                  "eventDateTime": "2026-12-20T10:00:00Z"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/events/" + eventId))
                .andExpect(jsonPath("$.id").value(eventId.toString()))
                .andExpect(jsonPath("$.organizerId").value(organizerId.toString()));
    }

    @Test
    void returns400ProblemDetailOnMalformedDto() throws Exception {
        String token = JWT_FACTORY.token(UUID.randomUUID(), "events:write");

        mockMvc.perform(post("/api/events")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "",
                                  "location": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation Failed"))
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.location").exists())
                .andExpect(jsonPath("$.errors.eventDateTime").exists());
    }

    @Test
    void returns503WithRetryAfterWhenDynamicCreationDisabled() throws Exception {
        UUID organizerId = UUID.randomUUID();
        when(eventService.createEvent(eq(organizerId), any())).thenThrow(new EventCreationDisabledException());
        String token = JWT_FACTORY.token(organizerId, "events:write");

        mockMvc.perform(post("/api/events")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Hackathon",
                                  "location": "Ljubljana",
                                  "eventDateTime": "2026-12-20T10:00:00Z"
                                }
                                """))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "60"));
    }

    @Test
    void internalOwnershipEndpointAllowsGuestsWriteScopeWithoutEventsRead() throws Exception {
        UUID organizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        OffsetDateTime dt = OffsetDateTime.of(2026, 12, 20, 10, 0, 0, 0, ZoneOffset.UTC);
        when(eventService.verifyOwnership(organizerId, eventId))
                .thenReturn(new EventOwnershipResponse(eventId, organizerId, "Hackathon", "Ljubljana", dt, EventStatus.ACTIVE, true));

        String guestOnlyToken = JWT_FACTORY.token(organizerId, "guests:write");

        mockMvc.perform(get("/internal/events/{eventId}/ownership", eventId)
                        .header("Authorization", "Bearer " + guestOnlyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownedByCaller").value(true))
                .andExpect(jsonPath("$.eventId").value(eventId.toString()));
    }

    @Test
    void returns404ForUnownedOrMissingEvent() throws Exception {
        UUID organizerId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        when(eventService.getEvent(organizerId, eventId)).thenThrow(new EventNotFoundException(eventId));

        String token = JWT_FACTORY.token(organizerId, "events:read");

        mockMvc.perform(get("/api/events/{eventId}", eventId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Event Not Found"));
    }
}
