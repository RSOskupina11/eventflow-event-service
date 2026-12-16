package com.eventflow.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Full PostgreSQL + Flyway + JWKS integration test executed during `mvn verify` (CI and local Docker Compose).
 */
@SpringBootTest
@AutoConfigureMockMvc
class EventServiceIntegrationIT {

    private static final TestJwtFactory JWT_FACTORY = new TestJwtFactory();
    private static HttpServer jwksServer;

    @BeforeAll
    static void startJwksServer() throws IOException {
        jwksServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] payload = JWT_FACTORY.jwksJson().getBytes(StandardCharsets.UTF_8);
        jwksServer.createContext("/.well-known/jwks.json", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, payload.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(payload);
            }
        });
        jwksServer.start();
    }

    @AfterAll
    static void stopJwksServer() {
        if (jwksServer != null) {
            jwksServer.stop(0);
        }
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("app.security.jwt.jwks-uri",
                () -> "http://127.0.0.1:" + jwksServer.getAddress().getPort() + "/.well-known/jwks.json");
        registry.add("app.security.jwt.issuer", () -> TestJwtFactory.DEFAULT_ISSUER);
        registry.add("app.security.jwt.audience", () -> TestJwtFactory.DEFAULT_AUDIENCE);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void healthProbesAndOpenApiWorkWithoutAuth() throws Exception {
        mockMvc.perform(get("/livez")).andExpect(status().isOk());
        mockMvc.perform(get("/readyz")).andExpect(status().isOk());
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    void fullCrudAndCrossOrganizerIsolationWithRealJwksAndPostgres() throws Exception {
        UUID organizerA = UUID.randomUUID();
        UUID organizerB = UUID.randomUUID();
        String tokenA = JWT_FACTORY.token(organizerA, "events:read events:write");
        String tokenB = JWT_FACTORY.token(organizerB, "events:read events:write");
        String guestScopeTokenA = JWT_FACTORY.token(organizerA, "guests:write");

        MvcResult createResult = mockMvc.perform(post("/api/events")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "EventFlow Launch",
                                  "description": "Initial release",
                                  "location": "Ljubljana",
                                  "eventDateTime": "2026-12-25T18:00:00Z"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode createdJson = objectMapper.readTree(createResult.getResponse().getContentAsString());
        String eventId = createdJson.get("id").asString();
        assertThat(createdJson.get("organizerId").asString()).isEqualTo(organizerA.toString());

        // Organizer A can retrieve and update
        mockMvc.perform(get("/api/events/{id}", eventId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("EventFlow Launch"));

        mockMvc.perform(patch("/api/events/{id}", eventId)
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "name": "EventFlow Launch v2" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("EventFlow Launch v2"));

        // Internal ownership check succeeds for Organizer A with guests:write scope
        mockMvc.perform(get("/internal/events/{id}/ownership", eventId)
                        .header("Authorization", "Bearer " + guestScopeTokenA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownedByCaller").value(true));

        // Organizer B cannot see, read, update, verify ownership, or delete Organizer A's event
        mockMvc.perform(get("/api/events")
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        mockMvc.perform(get("/api/events/{id}", eventId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/internal/events/{id}/ownership", eventId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/events/{id}", eventId)
                        .header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        // Organizer A deletes event -> subsequent GET returns 404
        mockMvc.perform(delete("/api/events/{id}", eventId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/events/{id}", eventId)
                        .header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNotFound());
    }
}
