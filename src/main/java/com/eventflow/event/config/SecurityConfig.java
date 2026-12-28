package com.eventflow.event.config;

import com.eventflow.event.security.AudienceValidator;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

  static boolean isValidUuid(String subject) {
    if (subject == null) {
      return false;
    }
    try {
      return UUID.fromString(subject).toString().equalsIgnoreCase(subject);
    } catch (IllegalArgumentException ex) {
      return false;
    }
  }

  static Collection<GrantedAuthority> extractScopeAuthorities(Jwt jwt) {
    List<GrantedAuthority> authorities = new ArrayList<>();
    Object scopeClaim = jwt.getClaim("scope");
    if (scopeClaim == null) {
      scopeClaim = jwt.getClaim("scp");
    }
    if (scopeClaim instanceof String scopeString) {
      for (String token : scopeString.trim().split("\\s+")) {
        if (!token.isBlank()) {
          authorities.add(new SimpleGrantedAuthority("SCOPE_" + token));
        }
      }
    } else if (scopeClaim instanceof Collection<?> scopeList) {
      for (Object item : scopeList) {
        if (item != null && !item.toString().isBlank()) {
          authorities.add(new SimpleGrantedAuthority("SCOPE_" + item.toString().trim()));
        }
      }
    }
    return authorities;
  }

  @Bean
  SecurityFilterChain securityFilterChain(
    HttpSecurity http,
    JwtAuthenticationConverter jwtAuthenticationConverter,
    EventSettings settings
  ) throws Exception {
    http
      .csrf(AbstractHttpConfigurer::disable)
      .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
      .formLogin(AbstractHttpConfigurer::disable)
      .httpBasic(AbstractHttpConfigurer::disable)
      .authorizeHttpRequests(auth -> {
        auth.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
        auth.requestMatchers(HttpMethod.GET, "/actuator/prometheus")
          .access((authentication, context) -> new AuthorizationDecision(
            context.getRequest().getAttribute("jakarta.servlet.request.X509Certificate")
              instanceof java.security.cert.X509Certificate[] chain && chain.length > 0
          ));
        auth.requestMatchers("/actuator/prometheus").denyAll();
        auth.requestMatchers(
          "/livez",
          "/readyz",
          "/actuator/health",
          "/actuator/health/**",
          "/actuator/info"
        ).permitAll();
        if (settings.isApiDocsEnabled()) {
          auth.requestMatchers(
            "/swagger-ui.html",
            "/swagger-ui/**",
            "/v3/api-docs",
            "/v3/api-docs/**",
            "/v3/api-docs.yaml"
          ).permitAll();
        }
        auth.anyRequest().authenticated();
      })
      .oauth2ResourceServer(oauth2 -> oauth2
        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
      )
      .exceptionHandling(exceptions -> exceptions
        .authenticationEntryPoint(new BearerTokenAuthenticationEntryPoint())
      );

    return http.build();
  }

  @Bean
  JwtDecoder jwtDecoder(EventSettings settings) {
    NimbusJwtDecoder decoder = NimbusJwtDecoder
      .withJwkSetUri(settings.getJwksUri())
      .jwsAlgorithm(SignatureAlgorithm.RS256)
      .build();

    JwtClaimValidator<Instant> expirationRequired = new JwtClaimValidator<>(
      JwtClaimNames.EXP,
      expiration -> expiration != null
    );
    JwtClaimValidator<String> subjectUuidValidator = new JwtClaimValidator<>(
      JwtClaimNames.SUB,
      SecurityConfig::isValidUuid
    );

    OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
      JwtValidators.createDefaultWithIssuer(settings.getJwtIssuer()),
      new AudienceValidator(settings.getJwtAudience()),
      expirationRequired,
      subjectUuidValidator
    );
    decoder.setJwtValidator(validator);
    return decoder;
  }

  @Bean
  JwtAuthenticationConverter jwtAuthenticationConverter() {
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(SecurityConfig::extractScopeAuthorities);
    return converter;
  }
}
