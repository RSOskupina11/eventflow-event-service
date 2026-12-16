package com.eventflow.event.web.error;

public class EventCreationDisabledException extends RuntimeException {

    public EventCreationDisabledException() {
        super("Event creation is temporarily disabled by service configuration");
    }
}
