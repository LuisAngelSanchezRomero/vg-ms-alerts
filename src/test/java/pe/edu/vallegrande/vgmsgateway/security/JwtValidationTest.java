package pe.edu.vallegrande.vgmsgateway.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * Real JWT validation (SEC-004, section 11): signed with a test RSA key published in a local JWKS,
 * with the same issuer and audience the configuration requires. No mocked decoder.
 */
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class JwtValidationTest {

    private static final String ISSUER = "http://test-issuer/realms/PRS";
    private static final RSAKey KEY;
    private static final RSAKey OTHER_KEY;
    private static final HttpServer JWKS;

    static {
        try {
            KEY = new RSAKeyGenerator(2048).keyID("k1").generate();
            OTHER_KEY = new RSAKeyGenerator(2048).keyID("k1").generate();
            byte[] body = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            JWKS = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            JWKS.createContext("/certs", ex -> {
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, body.length);
                ex.getResponseBody().write(body);
                ex.close();
            });
            // A service whose event stream breaks halfway, after the gateway has sent the 200.
            JWKS.createContext("/api/v1/notifications/stream", ex -> {
                ex.getResponseHeaders().add("Content-Type", "text/event-stream");
                ex.sendResponseHeaders(200, 0);
                ex.getResponseBody().write("data: hi\n\n".getBytes(StandardCharsets.UTF_8));
                ex.getResponseBody().flush();
                throw new IOException("stream cut");
            });
            JWKS.start();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void jwt(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> ISSUER);
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/certs");
        registry.add("spring.security.oauth2.resourceserver.jwt.audiences", () -> "prs-api");
        registry.add("GATEWAY_NOTIFICATIONS_URI", () -> "http://127.0.0.1:" + JWKS.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        JWKS.stop(0);
    }

    @Autowired
    private Environment env;

    private WebTestClient client;

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToServer().baseUrl("http://localhost:" + env.getProperty("local.server.port")).build();
    }

    private static String token(RSAKey key, String issuer, String audience, Instant expires) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(issuer).subject("kc-1").audience(audience)
                .issueTime(Date.from(Instant.now().minusSeconds(60))).expirationTime(Date.from(expires))
                .claim("realm_access", Map.of("roles", List.of("SUPER_ADMIN")))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    private WebTestClient.ResponseSpec profile(String token) {
        return client.get().uri("/api/auth/profile").header("Authorization", "Bearer " + token).exchange();
    }

    private static Instant inOneHour() {
        return Instant.now().plusSeconds(3600);
    }

    @Test
    void validToken_authenticates() throws Exception {
        // Without the users service running there is no 2xx; it is enough that it is not 401.
        profile(token(KEY, ISSUER, "prs-api", inOneHour()))
                .expectStatus().value(status -> assertNotEquals(401, status));
    }

    @Test
    void expiredToken_401() throws Exception {
        profile(token(KEY, ISSUER, "prs-api", Instant.now().minusSeconds(600))).expectStatus().isUnauthorized();
    }

    @Test
    void wrongIssuer_401() throws Exception {
        profile(token(KEY, "http://other-keycloak/realms/PRS", "prs-api", inOneHour())).expectStatus().isUnauthorized();
    }

    @Test
    void wrongAudience_401() throws Exception {
        profile(token(KEY, ISSUER, "account", inOneHour())).expectStatus().isUnauthorized();
    }

    @Test
    void foreignKeySignature_401() throws Exception {
        profile(token(OTHER_KEY, ISSUER, "prs-api", inOneHour())).expectStatus().isUnauthorized();
    }

    /** SEC-018: the SSE token travels in the query; an error after the 200 must be logged without it (STD-074). */
    @Test
    void brokenStream_isLoggedWithoutTheQueryToken(CapturedOutput output) throws Exception {
        String token = token(KEY, ISSUER, "prs-api", inOneHour());
        var body = client.get().uri("/api/v1/notifications/stream?access_token={t}", token).exchange()
                .expectStatus().isOk()
                .returnResult(String.class).getResponseBody();

        // The client still sees the cut: the stream ends with an error, not as if it were complete.
        assertThatThrownBy(() -> body.collectList().block(Duration.ofSeconds(10))).hasMessageContaining("prematurely closed");
        for (int i = 0; i < 50 && !output.getOut().contains("PrematureCloseException"); i++) {
            Thread.sleep(100);
        }
        assertThat(output.getAll())
                .contains("Gateway error after the response started on GET /api/v1/notifications/stream requestId=",
                        "PrematureCloseException")
                .doesNotContain(token, "access_token=ey");
    }
}
