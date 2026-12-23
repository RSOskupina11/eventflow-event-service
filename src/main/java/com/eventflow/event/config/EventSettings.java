package com.eventflow.event.config;

import com.eventflow.etcd.config.ConfigurationProvider;
import com.eventflow.etcd.config.DynamicProperty;
import com.eventflow.etcd.config.DynamicSchema;
import com.eventflow.etcd.config.ServiceSettings;
import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

@Component
@JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.NONE,
  getterVisibility = JsonAutoDetect.Visibility.NONE, isGetterVisibility = JsonAutoDetect.Visibility.NONE)
public class EventSettings extends ServiceSettings {
  private static final DynamicProperty<Boolean> CREATION_ENABLED =
    DynamicProperty.flag("app.events.creation-enabled");
  private static final DynamicProperty<Integer> MAX_EVENTS_PER_ORGANIZER =
    DynamicProperty.integer("app.events.max-events-per-organizer", 1, 10000);
  private static final DynamicProperty<Integer> DEFAULT_PAGE_SIZE =
    DynamicProperty.integer("app.events.default-page-size", 1, 100);
  private static final DynamicProperty<Integer> MAX_PAGE_SIZE =
    DynamicProperty.integer("app.events.max-page-size", 1, 500);

  public EventSettings(ConfigurationProvider configuration) {
    super(configuration);
  }

  @Bean
  public static DynamicSchema dynamicSchema() {
    return DynamicSchema.of(CREATION_ENABLED,
      MAX_EVENTS_PER_ORGANIZER,
      DEFAULT_PAGE_SIZE,
      MAX_PAGE_SIZE);
  }

  public Snapshot snapshot() {
    var current = getDynamic();
    return new Snapshot(
      current.get(CREATION_ENABLED),
      current.get(MAX_EVENTS_PER_ORGANIZER),
      current.get(DEFAULT_PAGE_SIZE),
      current.get(MAX_PAGE_SIZE));
  }

  public boolean isCreationEnabled() {
    return getDynamic(CREATION_ENABLED);
  }

  public int getMaxEventsPerOrganizer() {
    return getDynamic(MAX_EVENTS_PER_ORGANIZER);
  }

  public int getDefaultPageSize() {
    return getDynamic(DEFAULT_PAGE_SIZE);
  }

  public int getMaxPageSize() {
    return getDynamic(MAX_PAGE_SIZE);
  }

  public String getJwksUri() {
    String key = "app.security.jwt.jwks-uri";
    String value = getProperty(key, String.class);
    if (value.isBlank()) throw new IllegalArgumentException("Blank property: " + key);
    return value;
  }

  public String getJwtIssuer() {
    String key = "app.security.jwt.issuer";
    String value = getProperty(key, String.class);
    if (value.isBlank()) throw new IllegalArgumentException("Blank property: " + key);
    return value;
  }

  public String getJwtAudience() {
    String key = "app.security.jwt.audience";
    String value = getProperty(key, String.class);
    if (value.isBlank()) throw new IllegalArgumentException("Blank property: " + key);
    return value;
  }

  public boolean isApiDocsEnabled() {
    return getProperty("springdoc.api-docs.enabled", Boolean.class);
  }

  @JsonIgnore
  public String getDatabasePassword() {
    return getProperty("spring.datasource.password", String.class);
  }

  public record Snapshot(
    boolean creationEnabled,
    int maxEventsPerOrganizer,
    int defaultPageSize,
    int maxPageSize) {
  }
}
