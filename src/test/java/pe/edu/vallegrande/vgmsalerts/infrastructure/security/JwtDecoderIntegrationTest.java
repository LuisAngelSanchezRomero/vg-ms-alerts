package pe.edu.vallegrande.vgmsalerts.infrastructure.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;
import org.springframework.security.web.server.WebFilterChainProxy;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Date;
import java.util.List;

class JwtDecoderIntegrationTest {

    private static final String EXPECTED_ISSUER = "http://localhost:8080/auth/realms/PRS";

    private NimbusReactiveJwtDecoder realDecoder;
    private RSASSASigner signer;
    private WebTestClient realClient;

    @RestController
    static class DummySecurityController {
        @GetMapping("/api/alerts/test-secure")
        public Mono<String> secureEndpoint() {
            return Mono.just("{\"status\":\"ok\"}");
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();
        RSAPublicKey publicKey = (RSAPublicKey) kp.getPublic();
        RSAPrivateKey privateKey = (RSAPrivateKey) kp.getPrivate();

        realDecoder = NimbusReactiveJwtDecoder.withPublicKey(publicKey).build();
        OAuth2TokenValidator<Jwt> withIssuer = JwtValidators.createDefaultWithIssuer(EXPECTED_ISSUER);
        realDecoder.setJwtValidator(withIssuer);

        signer = new RSASSASigner(privateKey);

        ServerAuthenticationEntryPoint authEntryPoint = (exchange, ex) -> {
            var resp = exchange.getResponse();
            resp.setStatusCode(HttpStatus.UNAUTHORIZED);
            resp.getHeaders().setContentType(MediaType.APPLICATION_JSON);
            byte[] bytes = "{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Authentication credentials missing or invalid.\"}".getBytes();
            return resp.writeWith(Mono.just(resp.bufferFactory().wrap(bytes)));
        };

        ServerHttpSecurity http = ServerHttpSecurity.http();
        http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .exceptionHandling(ex -> ex.authenticationEntryPoint(authEntryPoint))
                .authorizeExchange(ex -> ex.anyExchange().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(authEntryPoint)
                        .jwt(jwt -> jwt.jwtDecoder(realDecoder))
                );

        realClient = WebTestClient.bindToController(new DummySecurityController())
                .webFilter(new WebFilterChainProxy(List.of(http.build())))
                .build();
    }

    @Test
    @DisplayName("SEC-023-B: Real cryptographic decoder directly rejects expired token with JwtValidationException")
    void realDecoderRejectsExpiredToken() throws Exception {
        SignedJWT expiredJwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(),
                new JWTClaimsSet.Builder()
                        .issuer(EXPECTED_ISSUER)
                        .subject("user-expired")
                        .issueTime(new Date(System.currentTimeMillis() - 7200_000))
                        .expirationTime(new Date(System.currentTimeMillis() - 3600_000))
                        .claim("roles", List.of("USER"))
                        .build()
        );
        expiredJwt.sign(signer);

        StepVerifier.create(realDecoder.decode(expiredJwt.serialize()))
                .expectError(JwtValidationException.class)
                .verify();
    }

    @Test
    @DisplayName("SEC-023-B: Real cryptographic decoder directly rejects token with wrong issuer")
    void realDecoderRejectsIncorrectIssuer() throws Exception {
        SignedJWT wrongIssuerJwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(),
                new JWTClaimsSet.Builder()
                        .issuer("http://untrusted-issuer.org/auth")
                        .subject("user-attacker")
                        .issueTime(new Date())
                        .expirationTime(new Date(System.currentTimeMillis() + 3600_000))
                        .claim("roles", List.of("USER"))
                        .build()
        );
        wrongIssuerJwt.sign(signer);

        StepVerifier.create(realDecoder.decode(wrongIssuerJwt.serialize()))
                .expectError(JwtValidationException.class)
                .verify();
    }

    @Test
    @DisplayName("SEC-023-B: Web request with expired token is rejected with HTTP 401 Unauthorized")
    void webRequestWithExpiredTokenReturns401() throws Exception {
        SignedJWT expiredJwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(),
                new JWTClaimsSet.Builder()
                        .issuer(EXPECTED_ISSUER)
                        .subject("user-expired")
                        .issueTime(new Date(System.currentTimeMillis() - 7200_000))
                        .expirationTime(new Date(System.currentTimeMillis() - 3600_000))
                        .claim("roles", List.of("USER"))
                        .build()
        );
        expiredJwt.sign(signer);

        realClient.get()
                .uri("/api/alerts/test-secure")
                .header("Authorization", "Bearer " + expiredJwt.serialize())
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("SEC-023-B: Web request with incorrect issuer token is rejected with HTTP 401 Unauthorized")
    void webRequestWithWrongIssuerReturns401() throws Exception {
        SignedJWT wrongIssuerJwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(),
                new JWTClaimsSet.Builder()
                        .issuer("http://malicious-issuer.com/realms/hacked")
                        .subject("user-attacker")
                        .issueTime(new Date())
                        .expirationTime(new Date(System.currentTimeMillis() + 3600_000))
                        .claim("roles", List.of("USER"))
                        .build()
        );
        wrongIssuerJwt.sign(signer);

        realClient.get()
                .uri("/api/alerts/test-secure")
                .header("Authorization", "Bearer " + wrongIssuerJwt.serialize())
                .exchange()
                .expectStatus().isUnauthorized();
    }
}
