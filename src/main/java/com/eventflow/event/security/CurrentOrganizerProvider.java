package com.eventflow.event.security;

import java.util.UUID;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Extracts the authenticated organizer UUID exclusively from the validated JWT subject claim.
 */
@Component
public class CurrentOrganizerProvider {

    public UUID requireOrganizerId(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new BadCredentialsException("Missing authenticated principal");
        }
        String subject = null;
        if (authentication instanceof JwtAuthenticationToken jwtAuth) {
            subject = jwtAuth.getToken().getSubject();
        } else if (authentication.getPrincipal() instanceof Jwt jwt) {
            subject = jwt.getSubject();
        } else {
            subject = authentication.getName();
        }
        if (subject == null || subject.isBlank()) {
            throw new BadCredentialsException("JWT subject claim is missing");
        }
        try {
            return UUID.fromString(subject);
        } catch (IllegalArgumentException ex) {
            throw new BadCredentialsException("JWT subject claim is not a valid UUID", ex);
        }
    }
}
