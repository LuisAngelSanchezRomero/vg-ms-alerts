package pe.edu.vallegrande.vgmsgateway.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.server.resource.web.server.authentication.ServerBearerTokenAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.web.access.server.BearerTokenServerAccessDeniedHandler;
import org.springframework.security.web.server.SecurityWebFilterChain;
import pe.edu.vallegrande.vgmsgateway.filter.RequestAuditFilter;
import org.springframework.web.cors.reactive.CorsConfigurationSource;

import java.util.Set;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    private static final String SUPER_ADMIN_ROLE = "SUPER_ADMIN";
    private static final String ADMIN_ROLE = "ADMIN";
    private static final String MUNICIPALITY_ADMIN_ROLE = "MUNICIPALIDAD_ADMIN";
    private static final String ENTITY_ADMIN_ROLE = "ENTIDAD_ADMIN";
    private static final String CENTRAL_OPERATOR_ROLE = "OPERADOR_CENTRAL";
    private static final String ENTITY_OPERATOR_ROLE = "OPERADOR_ENTIDAD";
    private static final String OPERATOR_ROLE = "OPERADOR";
    private static final String ANALYST_ROLE = "ANALISTA";
    private static final String PLATFORM_READER_ROLE = "PLATAFORMA_LECTOR";
    private static final String CITIZEN_ROLE = "CIUDADANO";
    private static final String USER_ROLE = "USER";
    private static final String LEGACY_USER_ROLE = "USUARIO";

    private static final String[] ALL_STAFF = {
            SUPER_ADMIN_ROLE, ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE, ENTITY_ADMIN_ROLE,
            CENTRAL_OPERATOR_ROLE, ENTITY_OPERATOR_ROLE, OPERATOR_ROLE, ANALYST_ROLE
    };

    private static final String[] OPERATORS = {
            SUPER_ADMIN_ROLE, ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE, ENTITY_ADMIN_ROLE,
            CENTRAL_OPERATOR_ROLE, ENTITY_OPERATOR_ROLE, OPERATOR_ROLE
    };

    private static final Set<String> SSE_QUERY_TOKEN_PATHS = Set.of(
            "/api/incidents/stream",
            "/api/v1/notifications/stream",
            "/api/entity-chat/ws"
    );

    private final KeycloakRealmRoleConverter roleConverter;
    private final CorsConfigurationSource corsConfigurationSource;

    public SecurityConfig(KeycloakRealmRoleConverter roleConverter,
                          CorsConfigurationSource corsConfigurationSource) {
        this.roleConverter = roleConverter;
        this.corsConfigurationSource = corsConfigurationSource;
    }

    @Bean
    public SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
        http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                // Without this, OPTIONS/401/500 go out without Access-Control-* and the browser reports CORS.
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .pathMatchers("/actuator/health", "/actuator/info").permitAll()

                        // ── Internal endpoints: never exposed via Gateway (SEC-025) ─────────
                        .pathMatchers(
                                "/internal/**",
                                "/api/*/internal/**",
                                "/api/incidents/*/scope",
                                "/api/incident/*/scope"
                        ).denyAll()

                        // ── vg-ms-auth (public: login, registration, selfie signature) ──────
                        .pathMatchers(HttpMethod.POST,
                                "/api/auth/login",
                                "/api/auth/register",
                                "/api/auth/registration/status",
                                "/api/auth/login/entity",
                                "/api/auth/login/municipality",
                                "/api/auth/login/operator").permitAll()
                        .pathMatchers(HttpMethod.GET, "/api/cloudinary/signature-registration").permitAll()
                        // Session gate after the Keycloak login: any valid token, even with no roles (pending account);
                        // vg-ms-auth decides whether this account may enter the requested context.
                        .pathMatchers(HttpMethod.GET, "/api/auth/session").authenticated()

                        // ── vg-ms-castigos (staff; the service checks the incident's entity/municipality) ──
                        .pathMatchers(HttpMethod.POST, "/api/penalties/incidents/*/alerts/*")
                                .hasAnyRole(SUPER_ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE, ENTITY_ADMIN_ROLE, ENTITY_OPERATOR_ROLE)
                        .pathMatchers(HttpMethod.GET, "/api/penalties/status/*", "/api/penalties/history")
                                .hasAnyRole(SUPER_ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE, ENTITY_ADMIN_ROLE, ENTITY_OPERATOR_ROLE, ANALYST_ROLE)
                        .pathMatchers("/api/penalties/**").denyAll()

                        // ── vg-ms-castigos (administration): the municipality can also modify/lift
                        //    (only penalties originated in it, checked by the service) ──
                        .pathMatchers(HttpMethod.PUT, "/api/auth/admin/users/*/penalty")
                                .hasAnyRole(SUPER_ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE)
                        .pathMatchers(HttpMethod.DELETE, "/api/auth/admin/users/*/penalty")
                                .hasAnyRole(SUPER_ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE)
                        .pathMatchers("/api/auth/admin/users/*/penalty").hasRole(SUPER_ADMIN_ROLE)
                        .pathMatchers("/api/auth/admin/penalties", "/api/auth/admin/penalties/**").hasRole(SUPER_ADMIN_ROLE)

                        // ── vg-ms-usuarios: global administration; reads also for the read-only platform role (SEC-007) ──
                        .pathMatchers(HttpMethod.GET, "/api/auth/admin/users", "/api/auth/admin/users/**",
                                "/api/auth/admin/roles", "/api/auth/admin/roles/**")
                                .hasAnyRole(SUPER_ADMIN_ROLE, PLATFORM_READER_ROLE)
                        .pathMatchers("/api/auth/admin/**").hasRole(SUPER_ADMIN_ROLE)

                        // ── vg-ms-usuarios: entity / municipality panel (scope in InstitutionIdResolver) ──
                        .pathMatchers("/api/auth/entity/users", "/api/auth/entity/users/**")
                                .hasAnyRole(SUPER_ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE, ENTITY_ADMIN_ROLE)
                        .pathMatchers(HttpMethod.GET, "/api/auth/entity/management")
                                .hasAnyRole(SUPER_ADMIN_ROLE, ENTITY_ADMIN_ROLE)
                        .pathMatchers(HttpMethod.GET, "/api/auth/entity/staff")
                                .hasAnyRole(SUPER_ADMIN_ROLE, ENTITY_ADMIN_ROLE, ENTITY_OPERATOR_ROLE)
                        .pathMatchers(HttpMethod.GET, "/api/auth/entity/my-entity", "/api/auth/entity/profile")
                                .hasAnyRole(SUPER_ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE, ENTITY_ADMIN_ROLE, ENTITY_OPERATOR_ROLE, ANALYST_ROLE)
                        // SEC-009-A: /reporter is not routed; vg-ms-incidentes reads it with its own service token.
                        .pathMatchers("/api/auth/entity/**").denyAll()

                        // ── vg-ms-auth: first password of a user created by an admin (SEC-002; tenant checked in auth) ──
                        .pathMatchers(HttpMethod.POST, "/api/auth/credentials")
                                .hasAnyRole(SUPER_ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE, ENTITY_ADMIN_ROLE)

                        // Own password of a municipality owner account (titular claim checked in auth).
                        .pathMatchers(HttpMethod.PUT, "/api/auth/credentials/me").hasRole(MUNICIPALITY_ADMIN_ROLE)

                        // ── vg-ms-usuarios: own profile and penalty (any authenticated user) ──
                        .pathMatchers("/api/auth/profile", "/api/auth/penalty").authenticated()

                        // ── vg-ms-municipalidades: public branding; super admin management and municipal admin scope ──
                        .pathMatchers(HttpMethod.GET, "/api/municipalities/public/*").permitAll()
                        .pathMatchers("/api/municipalities", "/api/municipalities/**")
                                .hasAnyRole(SUPER_ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE)

                        // ── vg-ms-communications: audit, sync, entity chat/rooms and incident chats ──
                        .pathMatchers(HttpMethod.GET,
                                "/api/v1/entity-chats/messages/room/*/audit", "/api/v1/entity-chats/messages/*/audit",
                                "/api/entity-chat/messages/room/*/audit", "/api/entity-chat/messages/*/audit")
                                .hasAnyRole(SUPER_ADMIN_ROLE, ADMIN_ROLE)
                        .pathMatchers("/api/v1/entity-chats/sync/**", "/api/entity-chat/sync/**", "/api/sync/**")
                                .hasAnyRole(SUPER_ADMIN_ROLE, ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE, ENTITY_ADMIN_ROLE)
                        .pathMatchers("/ws", "/api/entity-chat/ws", "/api/chat-entidades/ws")
                                .hasAnyRole(ALL_STAFF)
                        .pathMatchers(HttpMethod.GET, "/api/v1/entity-chats/**", "/api/entity-chat/**", "/api/rooms/**")
                                .hasAnyRole(ALL_STAFF)
                        .pathMatchers(HttpMethod.POST, "/api/v1/entity-chats/**", "/api/entity-chat/**", "/api/rooms/**")
                                .hasAnyRole(OPERATORS)
                        .pathMatchers(HttpMethod.PUT, "/api/v1/entity-chats/**", "/api/entity-chat/**", "/api/rooms/**")
                                .hasAnyRole(OPERATORS)
                        .pathMatchers(HttpMethod.PATCH, "/api/v1/entity-chats/**", "/api/entity-chat/**", "/api/rooms/**")
                                .hasAnyRole(OPERATORS)
                        .pathMatchers(HttpMethod.DELETE, "/api/v1/entity-chats/**", "/api/entity-chat/**", "/api/rooms/**")
                                .hasAnyRole(OPERATORS)
                        .pathMatchers(HttpMethod.GET,
                                "/api/v1/incidents/*/chats/tactical", "/api/v1/incidents/*/chats/tactical/**",
                                "/api/incidents/*/chat/tactical", "/api/incidents/*/chat/tactical/**",
                                "/api/incident/*/chat/tactical", "/api/incident/*/chat/tactical/**")
                                .hasAnyRole(ALL_STAFF)
                        .pathMatchers(
                                "/api/v1/incidents/*/chats/tactical", "/api/v1/incidents/*/chats/tactical/**",
                                "/api/incidents/*/chat/tactical", "/api/incidents/*/chat/tactical/**",
                                "/api/incident/*/chat/tactical", "/api/incident/*/chat/tactical/**")
                                .hasAnyRole(OPERATORS)
                        .pathMatchers(HttpMethod.GET,
                                "/api/v1/incidents/*/chats", "/api/v1/incidents/*/chats/**",
                                "/api/incidents/*/chat", "/api/incidents/*/chat/**",
                                "/api/incident/*/chat", "/api/incident/*/chat/**")
                                .hasAnyRole(
                                        SUPER_ADMIN_ROLE, ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE, ENTITY_ADMIN_ROLE,
                                        CENTRAL_OPERATOR_ROLE, ENTITY_OPERATOR_ROLE, OPERATOR_ROLE, ANALYST_ROLE,
                                        CITIZEN_ROLE, USER_ROLE, LEGACY_USER_ROLE)
                        .pathMatchers(
                                "/api/v1/incidents/*/chats", "/api/v1/incidents/*/chats/**",
                                "/api/incidents/*/chat", "/api/incidents/*/chat/**",
                                "/api/incident/*/chat", "/api/incident/*/chat/**",
                                "/api/incident/*/messages/**")
                                .hasAnyRole(
                                        SUPER_ADMIN_ROLE, ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE, ENTITY_ADMIN_ROLE,
                                        CENTRAL_OPERATOR_ROLE, ENTITY_OPERATOR_ROLE, OPERATOR_ROLE,
                                        CITIZEN_ROLE, USER_ROLE, LEGACY_USER_ROLE)

                        // ── vg-ms-notifications: SSE stream, reads (incl. analyst), mutations (operators + citizens) ──
                        .pathMatchers(HttpMethod.POST, "/api/v1/notifications")
                                .hasAnyRole(OPERATORS)
                        .pathMatchers(HttpMethod.GET, "/api/v1/notifications/stream", "/api/v1/notifications")
                                .hasAnyRole(
                                        SUPER_ADMIN_ROLE, ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE, ENTITY_ADMIN_ROLE,
                                        CENTRAL_OPERATOR_ROLE, ENTITY_OPERATOR_ROLE, OPERATOR_ROLE, ANALYST_ROLE,
                                        CITIZEN_ROLE, USER_ROLE, LEGACY_USER_ROLE)
                        .pathMatchers(HttpMethod.PATCH, "/api/v1/notifications/*/read", "/api/v1/notifications/read-all")
                                .hasAnyRole(
                                        SUPER_ADMIN_ROLE, ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE, ENTITY_ADMIN_ROLE,
                                        CENTRAL_OPERATOR_ROLE, ENTITY_OPERATOR_ROLE, OPERATOR_ROLE,
                                        CITIZEN_ROLE, USER_ROLE, LEGACY_USER_ROLE)
                        .pathMatchers(HttpMethod.POST, "/api/v1/notifications/devices")
                                .hasAnyRole(
                                        SUPER_ADMIN_ROLE, ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE, ENTITY_ADMIN_ROLE,
                                        CENTRAL_OPERATOR_ROLE, ENTITY_OPERATOR_ROLE, OPERATOR_ROLE,
                                        CITIZEN_ROLE, USER_ROLE, LEGACY_USER_ROLE)
                        .pathMatchers(HttpMethod.DELETE, "/api/v1/notifications/devices", "/api/v1/notifications/devices/**")
                                .hasAnyRole(
                                        SUPER_ADMIN_ROLE, ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE, ENTITY_ADMIN_ROLE,
                                        CENTRAL_OPERATOR_ROLE, ENTITY_OPERATOR_ROLE, OPERATOR_ROLE,
                                        CITIZEN_ROLE, USER_ROLE, LEGACY_USER_ROLE)
                        .pathMatchers("/api/v1/notifications/**").denyAll()

                        // ── vg-ms-recursos & vg-ms-fleet-maintenance: operational resources & maintenance (staff only) ──
                        .pathMatchers(HttpMethod.GET, "/api/v1/resources", "/api/v1/resources/**",
                                "/api/resources", "/api/resources/**",
                                "/api/maintenance-orders", "/api/maintenance-orders/**")
                                .hasAnyRole(ALL_STAFF)
                        .pathMatchers("/api/v1/resources", "/api/v1/resources/**",
                                "/api/resources", "/api/resources/**",
                                "/api/maintenance-orders", "/api/maintenance-orders/**")
                                .hasAnyRole(OPERATORS)

                        // ── vg-ms-incidentes: Cloudinary signature & citizen alert tracking (authenticated) ──
                        .pathMatchers(HttpMethod.GET,
                                "/api/cloudinary/signature",
                                "/api/incidents/media/signature",
                                "/api/incident/media/signature",
                                "/api/incidents/media-signatures",
                                "/api/incident/media-signatures").authenticated()
                        .pathMatchers(HttpMethod.GET,
                                "/api/incidents/alert/*",
                                "/api/incident/alert/*",
                                "/api/incidents/alerts/*",
                                "/api/incident/alerts/*").authenticated()
                        .pathMatchers(HttpMethod.POST,
                                "/api/incidents/alert/*/evidence",
                                "/api/incident/alert/*/evidence",
                                "/api/incidents/alert/*/evidences",
                                "/api/incident/alert/*/evidences",
                                "/api/incidents/alerts/*/evidence",
                                "/api/incident/alerts/*/evidence",
                                "/api/incidents/alerts/*/evidences",
                                "/api/incident/alerts/*/evidences")
                                .hasAnyRole(CITIZEN_ROLE, USER_ROLE, LEGACY_USER_ROLE,
                                        ENTITY_OPERATOR_ROLE, ENTITY_ADMIN_ROLE, SUPER_ADMIN_ROLE, ADMIN_ROLE)
                        .pathMatchers(HttpMethod.POST,
                                "/api/incidents/process-alert",
                                "/api/incident/process-alert").authenticated()

                        // ── vg-ms-incidentes: operational mutations (operators & admins) ──
                        .pathMatchers(HttpMethod.POST,
                                "/api/incidents/manual",
                                "/api/incident/manual",
                                "/api/incidents/*/take",
                                "/api/incident/*/take",
                                "/api/incidents/*/verify",
                                "/api/incident/*/verify",
                                "/api/incidents/*/support",
                                "/api/incident/*/support",
                                "/api/incidents/*/transfer",
                                "/api/incident/*/transfer",
                                "/api/incidents/*/handoff",
                                "/api/incident/*/handoff",
                                "/api/incidents/*/dispatch",
                                "/api/incident/*/dispatch",
                                "/api/incidents/*/dispatches",
                                "/api/incident/*/dispatches",
                                "/api/incidents/*/logbook",
                                "/api/incident/*/logbook",
                                "/api/incidents/*/evidence",
                                "/api/incident/*/evidence",
                                "/api/incidents/*/split",
                                "/api/incident/*/split",
                                "/api/incidents/*/merge",
                                "/api/incident/*/merge",
                                "/api/incidents/*/close",
                                "/api/incident/*/close").hasAnyRole(OPERATORS)
                        .pathMatchers(HttpMethod.DELETE,
                                "/api/incidents/*/dispatch/*",
                                "/api/incident/*/dispatch/*",
                                "/api/incidents/*/dispatches/*",
                                "/api/incident/*/dispatches/*").hasAnyRole(OPERATORS)
                        .pathMatchers(HttpMethod.PATCH,
                                "/api/incidents/*/dispatch/*/status",
                                "/api/incident/*/dispatch/*/status",
                                "/api/incidents/*/dispatches/*/status",
                                "/api/incident/*/dispatches/*/status").hasAnyRole(OPERATORS)

                        // ── vg-ms-incidentes: queries, stats, enriched views and SSE streaming (staff only) ──
                        .pathMatchers(HttpMethod.GET,
                                "/api/incidents/my",
                                "/api/incident/my").hasAnyRole(OPERATORS)
                        .pathMatchers(HttpMethod.GET,
                                "/api/incidents/stream",
                                "/api/incident/stream",
                                "/api/incidents/stats",
                                "/api/incident/stats",
                                "/api/incidents/type/*",
                                "/api/incident/type/*",
                                "/api/incidents/enriched",
                                "/api/incidents/enriched/**",
                                "/api/incident/enriched",
                                "/api/incident/enriched/**",
                                "/api/incidents/*/linked-alerts",
                                "/api/incident/*/linked-alerts",
                                "/api/incidents",
                                "/api/incidents/**",
                                "/api/incident",
                                "/api/incident/**").hasAnyRole(ALL_STAFF)

                        // ── External maps: address search (municipalities, entities) and street route (incidents) ──
                        .pathMatchers(HttpMethod.GET, "/api/v1/geocoding/search", "/api/v1/geocoding/reverse")
                                .hasAnyRole(SUPER_ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE)
                        .pathMatchers(HttpMethod.GET, "/api/v1/routing/driving/*/*").hasAnyRole(ALL_STAFF)
                        .pathMatchers(HttpMethod.POST, "/api/v1/media/logos")
                                .hasAnyRole(SUPER_ADMIN_ROLE, MUNICIPALITY_ADMIN_ROLE)
                        .pathMatchers("/api/v1/geocoding/**", "/api/v1/routing/**", "/api/v1/media/**").denyAll()

                        // ── Gateway ─────────────────────────────────────────────────────────
                        .pathMatchers(HttpMethod.GET, "/api/admin/inventory").hasRole(SUPER_ADMIN_ROLE)

                        // Any other undeclared auth route is closed; the rest of /api (other teams) requires a token;
                        // non-API unmapped paths are denied by default (SEC-025).
                        .pathMatchers("/api/auth/**").denyAll()
                        .pathMatchers("/api/**").authenticated()
                        .anyExchange().denyAll()
                )
                .oauth2ResourceServer(oauth2 -> {
                    ServerBearerTokenAuthenticationConverter headerOnly = new ServerBearerTokenAuthenticationConverter();
                    ServerBearerTokenAuthenticationConverter withQuery = new ServerBearerTokenAuthenticationConverter();
                    withQuery.setAllowUriQueryParameter(true);
                    // ?access_token= only on SSE streams (the browser EventSource sends no headers);
                    // elsewhere a token in the URL would end up in proxy logs (SEC-018).
                    oauth2.bearerTokenConverter(exchange ->
                            SSE_QUERY_TOKEN_PATHS.contains(exchange.getRequest().getPath().pathWithinApplication().value())
                                    ? withQuery.convert(exchange)
                                    : headerOnly.convert(exchange));
                    oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(roleConverter));
                    // Role 403: Security stops before the gateway filters; record who it was for the audit log.
                    BearerTokenServerAccessDeniedHandler denied = new BearerTokenServerAccessDeniedHandler();
                    oauth2.accessDeniedHandler((exchange, ex) -> exchange.getPrincipal()
                            .filter(JwtAuthenticationToken.class::isInstance)
                            .doOnNext(p -> RequestAuditFilter.recordUser(exchange, ((JwtAuthenticationToken) p).getToken()))
                            .then(denied.handle(exchange, ex)));
                });
        return http.build();
    }
}
