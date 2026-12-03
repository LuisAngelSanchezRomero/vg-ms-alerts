package pe.edu.vallegrande.vgmsgateway.config;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/** Nominatim and OSRM are third parties: they get the query and nothing about the session (SEC-018). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ExternalGeoRoutesTest {

    private static volatile Headers received;
    private static final HttpServer EXTERNAL = startExternal();

    private static HttpServer startExternal() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                received = exchange.getRequestHeaders();
                exchange.getResponseHeaders().add("X-Received", exchange.getRequestURI().toString());
                exchange.getResponseHeaders().add("Set-Cookie", "tracker=1");
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void routes(DynamicPropertyRegistry registry) {
        registry.add("GATEWAY_GEOCODING_URI", () -> "http://localhost:" + EXTERNAL.getAddress().getPort());
        registry.add("GATEWAY_ROUTING_URI", () -> "http://localhost:" + EXTERNAL.getAddress().getPort());
    }

    @AfterAll
    static void stopExternal() {
        EXTERNAL.stop(0);
    }

    @TestConfiguration
    static class TestDecoder {
        /** The token text is the caller's only role. */
        @Bean
        ReactiveJwtDecoder reactiveJwtDecoder() {
            return token -> Mono.just(Jwt.withTokenValue(token)
                    .header("alg", "RS256")
                    .subject("kc-1")
                    .claim("mid", "muni-1")
                    .claim("eid", "ent-1")
                    .claim("realm_access", Map.of("roles", List.of(token)))
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(300))
                    .build());
        }
    }

    @Autowired
    private Environment env;

    private WebTestClient.ResponseSpec send(String method, String path, String role) {
        return WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + env.getProperty("local.server.port"))
                .build()
                .method(HttpMethod.valueOf(method)).uri(path)
                .header("Authorization", "Bearer " + role)
                .header("Cookie", "session=1")
                .header("Referer", "https://panel.example/incidents/i1")
                .header("X-Forwarded-For", "10.0.0.1")
                .header("X-Tenant-ID", "muni-1")
                .exchange();
    }

    @ParameterizedTest
    @CsvSource({
            "/api/v1/geocoding/search?q=canete&format=json,        /search?q=canete&format=json",
            "/api/v1/geocoding/reverse?lat=-13.07&lon=-76.38,      /reverse?lat=-13.07&lon=-76.38",
            "'/api/v1/routing/driving/-76.3,-13.1/-76.4,-13.2?overview=full', '/route/v1/driving/-76.3,-13.1;-76.4,-13.2?overview=full'"
    })
    void publicPathsReachTheExternalOnesWithoutTheSession(String publicPath, String served) {
        send("GET", publicPath, "MUNICIPALIDAD_ADMIN")
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-Received", served)
                .expectHeader().doesNotExist("Set-Cookie");

        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.addAll(received.keySet());
        assertThat(names).isSubsetOf("Accept", "Accept-Encoding", "Accept-Language", "Host", "User-Agent", "Content-Length");
        assertThat(received.getFirst("User-Agent")).isEqualTo("vg-ms-api-gateway");
        assertThat(received.getFirst("Host")).isEqualTo("localhost:" + EXTERNAL.getAddress().getPort());
    }

    @Test
    void rolesFollowTheScreensThatUseEachRoute() {
        for (String path : List.of("/api/v1/geocoding/search?q=a", "/api/v1/geocoding/reverse?lat=1&lon=1")) {
            send("GET", path, "SUPER_ADMIN").expectStatus().isOk();
            send("GET", path, "ANALISTA").expectStatus().isForbidden();
            send("GET", path, "CIUDADANO").expectStatus().isForbidden();
        }
        send("GET", "/api/v1/routing/driving/1,1/2,2", "OPERADOR_ENTIDAD").expectStatus().isOk();
        send("GET", "/api/v1/routing/driving/1,1/2,2", "CIUDADANO").expectStatus().isForbidden();
    }

    /** The gateway is not an open proxy: only these reads are routed. */
    @ParameterizedTest
    @CsvSource({
            "POST, /api/v1/geocoding/search",
            "GET,  /api/v1/geocoding/status",
            "GET,  /api/v1/geocoding/search/extra",
            "POST, /api/v1/routing/driving/1/2",
            "GET,  /api/v1/routing/driving/1",
            "GET,  /api/v1/routing/table/1"
    })
    void anythingElseIsNotRouted(String method, String path) {
        send(method, path, "SUPER_ADMIN")
                .expectStatus().is4xxClientError()
                .expectHeader().doesNotExist("X-Received");
    }
}
