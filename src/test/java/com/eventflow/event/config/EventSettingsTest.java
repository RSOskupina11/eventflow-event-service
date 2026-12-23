package com.eventflow.event.config;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class EventSettingsTest {
  @Test
  void appliesOnlyValidSnapshots() {
    var provider = TestSettings.provider();
    var properties = new EventSettings(provider);
    assertTrue(properties.isCreationEnabled());
    provider.update(Map.of("app.events.creation-enabled", "false"));
    assertFalse(properties.isCreationEnabled());
    assertThrows(IllegalArgumentException.class,
      () -> provider.update(Map.of("app.events.creation-enabled", "invalid")));
    assertThrows(IllegalArgumentException.class,
      () -> provider.update(Map.of("app.events.max-events-per-organizer", "10001")));
    assertThrows(IllegalArgumentException.class,
      () -> provider.update(Map.of("app.events.default-page-size", "101")));
    assertThrows(IllegalArgumentException.class,
      () -> provider.update(Map.of("app.events.max-page-size", "501")));
    assertFalse(properties.isCreationEnabled());
    provider.update(Map.of());
    assertTrue(properties.isCreationEnabled());
  }

  @Test
  void capturedSnapshotSurvivesLaterChanges() {
    var provider = TestSettings.provider();
    var properties = new EventSettings(provider);
    var before = properties.snapshot();
    provider.update(Map.of(
      "app.events.max-events-per-organizer", "15",
      "app.events.default-page-size", "10",
      "app.events.max-page-size", "30"));
    var after = properties.snapshot();
    assertEquals(20, before.defaultPageSize());
    assertEquals(100, before.maxPageSize());
    assertEquals(10, after.defaultPageSize());
    assertEquals(30, after.maxPageSize());
    assertEquals(10, properties.getDefaultPageSize());
    assertEquals(30, properties.getMaxPageSize());
    assertEquals(15, properties.getMaxEventsPerOrganizer());
    assertEquals(50, before.maxEventsPerOrganizer());
    assertEquals(15, after.maxEventsPerOrganizer());
    assertEquals(50, provider.getProperty("app.events.max-events-per-organizer", Integer.class).intValue());
  }
}
