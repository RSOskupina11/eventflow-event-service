package com.eventflow.event.web.error;

public class EventQuotaExceededException extends RuntimeException {

    public EventQuotaExceededException(int maxAllowed) {
        super("Maximum active events per organizer reached (" + maxAllowed + ")");
    }
}
