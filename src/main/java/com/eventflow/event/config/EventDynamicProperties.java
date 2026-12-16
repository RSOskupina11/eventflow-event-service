package com.eventflow.event.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * Runtime-refreshable operational configuration for Event Service.
 * Backed by a dedicated Kubernetes dynamic ConfigMap in cluster environments
 * and safe defaults locally.
 */
@Component
@RefreshScope
@Validated
@ConfigurationProperties(prefix = "app.events")
public class EventDynamicProperties {

    private boolean creationEnabled = true;

    @Min(1)
    @Max(10000)
    private int maxEventsPerOrganizer = 50;

    @Min(1)
    @Max(100)
    private int defaultPageSize = 20;

    @Min(1)
    @Max(500)
    private int maxPageSize = 100;

    public boolean isCreationEnabled() {
        return creationEnabled;
    }

    public void setCreationEnabled(boolean creationEnabled) {
        this.creationEnabled = creationEnabled;
    }

    public int getMaxEventsPerOrganizer() {
        return maxEventsPerOrganizer;
    }

    public void setMaxEventsPerOrganizer(int maxEventsPerOrganizer) {
        this.maxEventsPerOrganizer = maxEventsPerOrganizer;
    }

    public int getDefaultPageSize() {
        return defaultPageSize;
    }

    public void setDefaultPageSize(int defaultPageSize) {
        this.defaultPageSize = defaultPageSize;
    }

    public int getMaxPageSize() {
        return maxPageSize;
    }

    public void setMaxPageSize(int maxPageSize) {
        this.maxPageSize = maxPageSize;
    }
}
