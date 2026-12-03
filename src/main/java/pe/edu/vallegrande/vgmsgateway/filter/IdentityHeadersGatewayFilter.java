package pe.edu.vallegrande.vgmsgateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Propagates the validated identity to the services (internal headers).
 * Services behind the gateway can read roles/user without revalidating if they trust the network.
 */
@Component
public class IdentityHeadersGatewayFilter implements GlobalFilter, Ordered {

    public static final String HDR_USER_ID = "X-User-Id";
    public static final String HDR_USER_SUBJECT = "X-User-Subject";
    public static final String HDR_USER_ROLES = "X-User-Roles";
    public static final String HDR_USER_EID = "X-User-Eid";
    public static final String HDR_USER_MID = "X-User-Mid";
    public static final String HDR_ORGANIZATION_ID = "X-Organization-Id";
    public static final String HDR_MUNICIPALITY_ID = "X-Municipality-Id";
    public static final String HDR_ENTITY_ID = "X-Entity-Id";
    public static final String HDR_TENANT_ID = "X-Tenant-Id";

    private static final java.util.Set<String> GLOBAL_PRIVILEGED_ROLES = java.util.Set.of(
            "SUPER_ADMIN",
            "ADMIN",
            "PLATAFORMA_LECTOR",
            "PLATFORM_READER"
    );

    private static final java.util.Set<String> SCOPED_STAFF_ROLES = java.util.Set.of(
            "MUNICIPALIDAD_ADMIN",
            "MUNICIPALITY_ADMIN",
            "ENTIDAD_ADMIN",
            "ENTITY_ADMIN",
            "OPERADOR_ENTIDAD",
            "ENTITY_OPERATOR",
            "OPERADOR_CENTRAL",
            "CENTRAL_OPERATOR",
            "OPERADOR",
            "OPERATOR",
            "ANALISTA",
            "ANALYST"
    );

    private static final java.util.Set<String> MUNICIPALITY_SCOPED_ROLES = java.util.Set.of(
            "MUNICIPALIDAD_ADMIN",
            "MUNICIPALITY_ADMIN"
    );

    private static final java.util.Set<String> ENTITY_SCOPED_ROLES = java.util.Set.of(
            "ENTIDAD_ADMIN",
            "ENTITY_ADMIN",
            "OPERADOR_ENTIDAD",
            "ENTITY_OPERATOR"
    );

    @Override
    public Mono<Void> filter(ServerWebExchange original, GatewayFilterChain chain) {
        // Never trust identity headers sent by the client.
        ServerWebExchange exchange = original.mutate()
                .request(req -> req.headers(headers -> {
                    headers.remove(HDR_USER_ID);
                    headers.remove(HDR_USER_SUBJECT);
                    headers.remove(HDR_USER_ROLES);
                    headers.remove(HDR_USER_EID);
                    headers.remove(HDR_USER_MID);
                    headers.remove(HDR_ORGANIZATION_ID);
                    headers.remove(HDR_MUNICIPALITY_ID);
                    headers.remove(HDR_ENTITY_ID);
                    headers.remove(HDR_TENANT_ID);
                }))
                .build();
        // The chain is invoked only once: chain.filter() completes empty and must not be re-triggered.
        return ReactiveSecurityContextHolder.getContext()
                .map(ctx -> ctx.getAuthentication())
                .filter(Authentication::isAuthenticated)
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .map(java.util.Optional::of)
                .defaultIfEmpty(java.util.Optional.empty())
                .flatMap(optionalAuth -> {
                    if (optionalAuth.isEmpty()) {
                        return chain.filter(exchange);
                    }
                    JwtAuthenticationToken tokenAuth = optionalAuth.get();
                    Jwt jwt = tokenAuth.getToken();
                    RequestAuditFilter.recordUser(exchange, jwt);
                    java.util.Set<String> normalizedRoles = resolveNormalizedRoles(tokenAuth, jwt);
                    if (isMissingRequiredScope(normalizedRoles, jwt)) {
                        return writeForbiddenScopeResponse(exchange);
                    }
                    return chain.filter(withIdentity(exchange, tokenAuth, jwt));
                });
    }

    static boolean requiresOrganizationScope(java.util.Set<String> roles) {
        if (roles == null || roles.isEmpty()) {
            return false;
        }
        boolean hasGlobalPrivilegedRole = roles.stream().anyMatch(GLOBAL_PRIVILEGED_ROLES::contains);
        if (hasGlobalPrivilegedRole) {
            return false;
        }
        return roles.stream().anyMatch(SCOPED_STAFF_ROLES::contains);
    }

    static boolean isMissingRequiredScope(java.util.Set<String> roles, Jwt jwt) {
        if (!requiresOrganizationScope(roles)) {
            return false;
        }
        String mid = resolveMunicipalityId(jwt);
        String eid = resolveEntityId(jwt);
        boolean hasMunicipalityRole = roles.stream().anyMatch(MUNICIPALITY_SCOPED_ROLES::contains);
        boolean hasEntityRole = roles.stream().anyMatch(ENTITY_SCOPED_ROLES::contains);
        if (hasMunicipalityRole && !hasEntityRole) {
            return mid.isBlank();
        }
        return firstNonBlank(mid, eid).isBlank();
    }

    static String resolveAuditOrganizationScope(Jwt jwt) {
        return firstNonBlank(resolveMunicipalityId(jwt), resolveEntityId(jwt));
    }

    static String resolveMunicipalityId(Jwt jwt) {
        return firstClaim(
                jwt,
                "mid",
                "municipality_id",
                "municipalityId",
                "organization_id",
                "organizationId",
                "tenant_id",
                "tenantId"
        );
    }

    static String resolveEntityId(Jwt jwt) {
        return firstClaim(
                jwt,
                "eid",
                "entity_id",
                "entityId",
                "institution_id",
                "institutionId"
        );
    }

    private static ServerWebExchange withIdentity(
            ServerWebExchange exchange,
            JwtAuthenticationToken tokenAuth,
            Jwt jwt
    ) {
        String eid = resolveEntityId(jwt);
        String mid = resolveMunicipalityId(jwt);
        String explicitOrg = firstClaim(jwt, "organization_id", "organizationId");
        String explicitTenant = firstClaim(jwt, "tenant_id", "tenantId");
        String organizationId = firstNonBlank(explicitOrg, mid, eid);
        String tenantId = firstNonBlank(explicitTenant, organizationId);
        String rolesHeader = firstNonBlank(joinRoles(jwt), joinAuthorities(tokenAuth));

        return exchange.mutate()
                .request(req -> req
                        .headers(headers -> {
                            headers.set(HDR_USER_SUBJECT, firstNonBlank(
                                    jwt.getClaimAsString("dni"),
                                    jwt.getClaimAsString("preferred_username"),
                                    jwt.getSubject()));
                            headers.set(HDR_USER_ID, firstNonBlank(
                                    jwt.getClaimAsString("uid"),
                                    jwt.getClaimAsString("dni"),
                                    jwt.getClaimAsString("preferred_username"),
                                    jwt.getSubject()));
                            headers.set(HDR_USER_ROLES, rolesHeader);
                            if (!eid.isBlank()) {
                                headers.set(HDR_USER_EID, eid);
                                headers.set(HDR_ENTITY_ID, eid);
                            }
                            if (!mid.isBlank()) {
                                headers.set(HDR_USER_MID, mid);
                                headers.set(HDR_MUNICIPALITY_ID, mid);
                            }
                            if (!organizationId.isBlank()) {
                                headers.set(HDR_ORGANIZATION_ID, organizationId);
                            }
                            if (!tenantId.isBlank()) {
                                headers.set(HDR_TENANT_ID, tenantId);
                            }
                        }))
                .build();
    }

    private static Mono<Void> writeForbiddenScopeResponse(ServerWebExchange exchange) {
        var response = exchange.getResponse();
        response.setStatusCode(org.springframework.http.HttpStatus.FORBIDDEN);
        response.getHeaders().setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        String body = "{\"timestamp\":\"" + java.time.Instant.now() + "\","
                + "\"status\":403,"
                + "\"error\":\"Forbidden\","
                + "\"message\":\"Authenticated staff role requires valid organization scope\"}";
        byte[] bytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
    }

    private static java.util.Set<String> resolveNormalizedRoles(JwtAuthenticationToken tokenAuth, Jwt jwt) {
        java.util.Set<String> result = new java.util.LinkedHashSet<>();
        addNormalizedRoles(result, tokenAuth.getAuthorities().stream()
                .map(org.springframework.security.core.GrantedAuthority::getAuthority)
                .toList());
        List<String> claimRoles = jwt.getClaimAsStringList("roles");
        if (claimRoles != null) {
            addNormalizedRoles(result, claimRoles);
        }
        Object realmAccess = jwt.getClaim("realm_access");
        if (realmAccess instanceof java.util.Map<?, ?> map
                && map.get("roles") instanceof Collection<?> collection) {
            addNormalizedRoles(result, collection.stream().map(String::valueOf).toList());
        }
        Object resourceAccess = jwt.getClaim("resource_access");
        if (resourceAccess instanceof java.util.Map<?, ?> clients) {
            for (Object entry : clients.values()) {
                if (entry instanceof java.util.Map<?, ?> clientMap
                        && clientMap.get("roles") instanceof Collection<?> collection) {
                    addNormalizedRoles(result, collection.stream().map(String::valueOf).toList());
                }
            }
        }
        return result;
    }

    private static void addNormalizedRoles(java.util.Set<String> target, Collection<String> source) {
        if (source == null) {
            return;
        }
        for (String role : source) {
            if (role == null || role.isBlank()) {
                continue;
            }
            String normalized = role.trim().toUpperCase(java.util.Locale.ROOT);
            if (normalized.startsWith("ROLE_")) {
                normalized = normalized.substring(5);
            }
            if (!normalized.isBlank()) {
                target.add(normalized);
            }
        }
    }

    private static String joinAuthorities(JwtAuthenticationToken tokenAuth) {
        return tokenAuth.getAuthorities().stream()
                .map(org.springframework.security.core.GrantedAuthority::getAuthority)
                .map(r -> r != null && r.startsWith("ROLE_") ? r.substring(5) : r)
                .filter(r -> r != null && !r.isBlank())
                .collect(Collectors.joining(","));
    }

    private static String joinRoles(Jwt jwt) {
        List<String> roles = jwt.getClaimAsStringList("roles");
        if (roles != null && !roles.isEmpty()) {
            return String.join(",", roles);
        }
        Object realmAccess = jwt.getClaim("realm_access");
        if (realmAccess instanceof java.util.Map<?, ?> map
                && map.get("roles") instanceof Collection<?> collection) {
            return collection.stream().map(String::valueOf).collect(Collectors.joining(","));
        }
        return "";
    }

    private static String firstClaim(Jwt jwt, String... claimNames) {
        for (String claimName : claimNames) {
            String value = jwt.getClaimAsString(claimName);
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return "";
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return "";
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE - 10;
    }
}
