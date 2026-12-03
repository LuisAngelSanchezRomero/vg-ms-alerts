package pe.edu.vallegrande.vgmsalerts.infrastructure.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import reactor.core.publisher.Mono;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Valida JWT emitidos por el proveedor OIDC configurado.
 * Sigue el estándar AS211 (PRS211_standards-Security).
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    public SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
        http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(exchanges -> exchanges
                        // Service-to-service (SEC-011): vg-ms-castigos with its Keycloak service token, read-only.
                        .pathMatchers(HttpMethod.GET, "/internal/alerts/**").hasRole("SVC_ALERTS_READ")
                        .pathMatchers("/internal/**").denyAll()
                        .pathMatchers(HttpMethod.POST, "/api/alerts").hasRole("CIUDADANO")
                        .pathMatchers(HttpMethod.GET, "/api/alerts", "/api/alerts/{id}", "/api/alerts/user/{id}")
                                .hasAnyRole("CIUDADANO", "USER", "OPERADOR_ENTIDAD", "ANALISTA", "ENTIDAD_ADMIN", "MUNICIPALIDAD_ADMIN", "SUPER_ADMIN")
                        .pathMatchers(HttpMethod.POST, "/api/alerts/{id}/evidence")
                                .hasAnyRole("CIUDADANO", "USER")
                        .pathMatchers(HttpMethod.PATCH, "/api/alerts/{id}/evidence")
                                .hasAnyRole("CIUDADANO", "USER")
                        .pathMatchers(HttpMethod.PATCH, "/api/alerts/{id}/cancel").hasRole("CIUDADANO")
                        .pathMatchers(HttpMethod.GET, "/api/alerts/type/**",
                                "/api/alerts/status/**",
                                "/api/alerts/priority/**",
                                "/api/alerts/stats/**")
                                .hasAnyRole("OPERADOR_ENTIDAD", "ANALISTA", "ENTIDAD_ADMIN", "MUNICIPALIDAD_ADMIN", "SUPER_ADMIN")
                        .pathMatchers(HttpMethod.DELETE, "/api/alerts/**").hasRole("SUPER_ADMIN")
                        .pathMatchers(HttpMethod.PUT, "/api/alerts/**")
                                .hasAnyRole("SUPER_ADMIN", "OPERADOR_ENTIDAD")
                        .pathMatchers(HttpMethod.DELETE, "/api/admin/**").hasRole("SUPER_ADMIN")
                        .pathMatchers("/api/admin/**").hasAnyRole("SUPER_ADMIN", "OPERADOR_ENTIDAD")
                        .pathMatchers("/api/health/database").hasRole("SUPER_ADMIN")
                        .pathMatchers("/actuator/health", "/actuator/info", "/api/health/**", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**", "/webjars/**").permitAll()
                        .anyExchange().denyAll()
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                );

        return http.build();
    }

    @Bean
    public ReactiveJwtDecoder jwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuerUri,
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwkSetUri,
            @Value("${spring.security.oauth2.resourceserver.jwt.audience:prs-api}") String audience) {
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder.withJwkSetUri(jwkSetUri).build();
        // SEC-004-D: Validar issuer Y audience para rechazar tokens dirigidos a otro recurso
        OAuth2TokenValidator<Jwt> issuerValidator = JwtValidators.createDefaultWithIssuer(issuerUri);
        OAuth2TokenValidator<Jwt> audienceValidator = new JwtClaimValidator<>(
                JwtClaimNames.AUD, (aud) -> aud != null && ((java.util.Collection<?>) aud).contains(audience));
        decoder.setJwtValidator(new org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator<>(
                issuerValidator, audienceValidator));
        return decoder;
    }

    @Bean
    public Converter<Jwt, Mono<AbstractAuthenticationToken>> jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(this::extractAuthorities);
        converter.setPrincipalClaimName("preferred_username");
        return new ReactiveJwtAuthenticationConverterAdapter(converter);
    }

    /**
     * Extrae roles desde claim "roles" (JWT propio/legacy) o
     * "realm_access.roles" (Keycloak estándar OIDC).
     */
    public Collection<GrantedAuthority> extractAuthorities(Jwt jwt) {
        List<String> roles = extractRolesFromJwt(jwt);
        return roles.stream()
                .distinct()
                .map(role -> role.startsWith("ROLE_") ? role : "ROLE_" + role)
                .map(SimpleGrantedAuthority::new)
                .collect(Collectors.toList());
    }

    public static List<String> extractRolesFromJwt(Jwt jwt) {
        if (jwt == null) {
            return new ArrayList<>();
        }
        List<String> roles = new ArrayList<>();

        // Claim plano "roles" — compatible con JWT propio y Keycloak configurado
        List<String> flatRoles = jwt.getClaimAsStringList("roles");
        if (flatRoles != null) {
            roles.addAll(flatRoles);
        }

        // realm_access.roles — estructura estándar de Keycloak
        Map<String, Object> realmAccess = jwt.getClaim("realm_access");
        if (realmAccess != null && realmAccess.get("roles") instanceof Collection<?> collection) {
            collection.stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .forEach(roles::add);
        }

        // resource_access.{client}.roles — roles de cliente si existen
        Map<String, Object> resourceAccess = jwt.getClaim("resource_access");
        if (resourceAccess != null) {
            resourceAccess.values().stream()
                    .filter(Map.class::isInstance)
                    .map(client -> (Map<?, ?>) client)
                    .map(clientMap -> clientMap.get("roles"))
                    .filter(Collection.class::isInstance)
                    .map(rolesList -> (Collection<?>) rolesList)
                    .flatMap(Collection::stream)
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .forEach(roles::add);
        }

        return roles.stream().filter(Objects::nonNull)
                .map(role -> role.startsWith("ROLE_") ? role.substring(5) : role)
                .distinct().collect(Collectors.toCollection(ArrayList::new));
    }
}
