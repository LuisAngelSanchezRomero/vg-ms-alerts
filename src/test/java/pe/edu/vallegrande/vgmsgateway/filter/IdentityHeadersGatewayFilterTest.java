package pe.edu.vallegrande.vgmsgateway.filter;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class IdentityHeadersGatewayFilterTest {

    private final IdentityHeadersGatewayFilter filter = new IdentityHeadersGatewayFilter();

    @Test
    void propagatesJwtIdentity() {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "HS512")
                .claim("uid", "usr-1").claim("dni", "12345678").claim("eid", "ent-1")
                .claim("roles", List.of("OPERADOR_ENTIDAD")).build();
        JwtAuthenticationToken auth = new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_OPERADOR_ENTIDAD")));
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
        AtomicInteger calls = new AtomicInteger();
        GatewayFilterChain chain = exchange -> {
            calls.incrementAndGet();
            forwarded.set(exchange);
            return Mono.empty();
        };

        filter.filter(MockServerWebExchange.from(MockServerHttpRequest.get("/api/x")), chain)
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(auth))
                .block();

        var headers = forwarded.get().getRequest().getHeaders();
        assertEquals("usr-1", headers.getFirst(IdentityHeadersGatewayFilter.HDR_USER_ID));
        assertEquals("12345678", headers.getFirst(IdentityHeadersGatewayFilter.HDR_USER_SUBJECT));
        assertEquals("OPERADOR_ENTIDAD", headers.getFirst(IdentityHeadersGatewayFilter.HDR_USER_ROLES));
        assertEquals("ent-1", headers.getFirst(IdentityHeadersGatewayFilter.HDR_USER_EID));
        assertEquals(1, calls.get(), "gateway filter chain must execute only once");
    }

    @Test
    void unauthenticated_stripsForgedHeaders() {
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
        MockServerHttpRequest spoofed = MockServerHttpRequest.get("/api/auth/login")
                .header(IdentityHeadersGatewayFilter.HDR_USER_ID, "admin")
                .header(IdentityHeadersGatewayFilter.HDR_USER_ROLES, "SUPER_ADMIN")
                .build();
        filter.filter(MockServerWebExchange.from(spoofed), exchange -> {
            forwarded.set(exchange);
            return Mono.empty();
        }).block();

        assertNull(forwarded.get().getRequest().getHeaders().getFirst(IdentityHeadersGatewayFilter.HDR_USER_ID));
        assertNull(forwarded.get().getRequest().getHeaders().getFirst(IdentityHeadersGatewayFilter.HDR_USER_ROLES));
        assertNull(forwarded.get().getRequest().getHeaders().getFirst(IdentityHeadersGatewayFilter.HDR_ORGANIZATION_ID));
        assertNull(forwarded.get().getRequest().getHeaders().getFirst(IdentityHeadersGatewayFilter.HDR_MUNICIPALITY_ID));
        assertNull(forwarded.get().getRequest().getHeaders().getFirst(IdentityHeadersGatewayFilter.HDR_ENTITY_ID));
        assertNull(forwarded.get().getRequest().getHeaders().getFirst(IdentityHeadersGatewayFilter.HDR_TENANT_ID));
    }

    @Test
    void setsOrganizationTenantHeaders_fromJwtClaimAliases() {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
        var jwt = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("t")
                .header("alg", "RS256")
                .subject("kc-2")
                .claim("uid", "usr-2")
                .claim("dni", "87654321")
                .claim("organization_id", "org-99")
                .claim("tenant_id", "tenant-5")
                .claim("institution_id", "inst-77")
                .claim("realm_access", java.util.Map.of("roles", java.util.List.of("ENTIDAD_ADMIN")))
                .build();
        var auth = new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken(
                jwt,
                java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ENTIDAD_ADMIN")));

        filter.filter(MockServerWebExchange.from(MockServerHttpRequest.get("/api/incidents").build()), exchange -> {
                    forwarded.set(exchange);
                    calls.incrementAndGet();
                    return Mono.empty();
                })
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(auth))
                .block();

        assertEquals(1, calls.get());
        var headers = forwarded.get().getRequest().getHeaders();
        assertEquals("org-99", headers.getFirst(IdentityHeadersGatewayFilter.HDR_USER_MID));
        assertEquals("org-99", headers.getFirst(IdentityHeadersGatewayFilter.HDR_MUNICIPALITY_ID));
        assertEquals("inst-77", headers.getFirst(IdentityHeadersGatewayFilter.HDR_USER_EID));
        assertEquals("inst-77", headers.getFirst(IdentityHeadersGatewayFilter.HDR_ENTITY_ID));
        assertEquals("org-99", headers.getFirst(IdentityHeadersGatewayFilter.HDR_ORGANIZATION_ID));
        assertEquals("tenant-5", headers.getFirst(IdentityHeadersGatewayFilter.HDR_TENANT_ID));
    }

    @Test
    void rejectsScopedStaffWithoutOrganizationScope_withForbidden_andDoesNotForward() {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var jwt = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("t")
                .header("alg", "RS256")
                .subject("kc-3")
                .claim("uid", "usr-3")
                .claim("dni", "11223344")
                .claim("realm_access", java.util.Map.of("roles", java.util.List.of("OPERADOR_ENTIDAD")))
                .build();
        var auth = new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken(
                jwt,
                java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_OPERADOR_ENTIDAD")));
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/incidents").build());

        filter.filter(exchange, ignored -> {
                    calls.incrementAndGet();
                    return Mono.empty();
                })
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(auth))
                .block();

        assertEquals(0, calls.get());
        assertEquals(403, exchange.getResponse().getStatusCode().value());
    }

    @Test
    void rejectsMunicipalityAdminWithoutMunicipalityScope_evenWhenOnlyEntityClaimPresent() {
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var jwt = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("t")
                .header("alg", "RS256")
                .subject("kc-4")
                .claim("uid", "usr-4")
                .claim("eid", "ent-only")
                .claim("realm_access", java.util.Map.of("roles", java.util.List.of("MUNICIPALIDAD_ADMIN")))
                .build();
        var auth = new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken(
                jwt,
                java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_MUNICIPALIDAD_ADMIN")));
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/municipalities/m1").build());

        filter.filter(exchange, ignored -> {
                    calls.incrementAndGet();
                    return Mono.empty();
                })
                .contextWrite(ReactiveSecurityContextHolder.withAuthentication(auth))
                .block();

        assertEquals(0, calls.get());
        assertEquals(403, exchange.getResponse().getStatusCode().value());
    }

    @Test
    void allowsGlobalRolesAndCitizenWithoutOrganizationScope() {
        for (String role : java.util.List.of("SUPER_ADMIN", "PLATAFORMA_LECTOR", "CIUDADANO")) {
            var calls = new java.util.concurrent.atomic.AtomicInteger();
            var jwt = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("t")
                    .header("alg", "RS256")
                    .subject("kc-" + role)
                    .claim("uid", "usr-" + role)
                    .claim("realm_access", java.util.Map.of("roles", java.util.List.of(role)))
                    .build();
            var auth = new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken(
                    jwt,
                    java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + role)));
            var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/incidents").build());

            filter.filter(exchange, ignored -> {
                        calls.incrementAndGet();
                        return Mono.empty();
                    })
                    .contextWrite(ReactiveSecurityContextHolder.withAuthentication(auth))
                    .block();

            assertEquals(1, calls.get(), "Expected forwarding without org scope for role " + role);
        }
    }
}
