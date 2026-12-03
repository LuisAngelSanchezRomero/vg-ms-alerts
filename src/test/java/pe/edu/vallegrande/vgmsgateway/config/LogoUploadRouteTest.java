package pe.edu.vallegrande.vgmsgateway.config;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.BodyInserters;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/** The signed logo upload reaches Cloudinary through the gateway (STD-006), with the file and without the session. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LogoUploadRouteTest {

    private static volatile Headers received;
    private static volatile String receivedBody;
    private static final HttpServer CLOUDINARY = startCloudinary();

    private static HttpServer startCloudinary() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                received = exchange.getRequestHeaders();
                receivedBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1);
                exchange.getResponseHeaders().add("X-Received", exchange.getRequestMethod() + " " + exchange.getRequestURI());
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
        registry.add("GATEWAY_CLOUDINARY_URI", () -> "http://localhost:" + CLOUDINARY.getAddress().getPort());
        registry.add("GATEWAY_CLOUDINARY_CLOUD_NAME", () -> "demo-cloud");
    }

    @AfterAll
    static void stopCloudinary() {
        CLOUDINARY.stop(0);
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
                    .claim("realm_access", Map.of("roles", List.of(token)))
                    .issuedAt(Instant.now())
                    .expiresAt(Instant.now().plusSeconds(300))
                    .build());
        }
    }

    @Autowired
    private Environment env;

    private WebTestClient.ResponseSpec upload(HttpMethod method, String path, String role) {
        MultipartBodyBuilder body = new MultipartBodyBuilder();
        body.part("file", "PNGDATA".getBytes(StandardCharsets.UTF_8)).filename("logo.png").contentType(MediaType.IMAGE_PNG);
        body.part("signature", "abc123");
        return WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + env.getProperty("local.server.port"))
                .build()
                .method(method).uri(path)
                .header("Authorization", "Bearer " + role)
                .header("Cookie", "session=1")
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(body.build()))
                .exchange();
    }

    @Test
    void theFileReachesTheConfiguredAccountWithoutTheSession() {
        upload(HttpMethod.POST, "/api/v1/media/logos", "MUNICIPALIDAD_ADMIN")
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-Received", "POST /v1_1/demo-cloud/image/upload");

        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.addAll(received.keySet());
        assertThat(names).isSubsetOf("Accept", "Accept-Encoding", "Accept-Language", "Content-Length", "Content-Type",
                "Host", "Transfer-Encoding", "User-Agent");
        assertThat(received.getFirst("Content-Type")).matches("multipart/form-data; ?boundary=.+");
        assertThat(receivedBody).contains("PNGDATA").contains("abc123");
    }

    @Test
    void onlyTheRolesThatEditMunicipalitiesCanUpload() {
        upload(HttpMethod.POST, "/api/v1/media/logos", "SUPER_ADMIN").expectStatus().isOk();
        upload(HttpMethod.POST, "/api/v1/media/logos", "ENTIDAD_ADMIN").expectStatus().isForbidden();
        upload(HttpMethod.POST, "/api/v1/media/logos", "CIUDADANO").expectStatus().isForbidden();
        upload(HttpMethod.PUT, "/api/v1/media/logos", "SUPER_ADMIN").expectStatus().is4xxClientError();
        upload(HttpMethod.POST, "/api/v1/media/other", "SUPER_ADMIN")
                .expectStatus().is4xxClientError()
                .expectHeader().doesNotExist("X-Received");
    }
}
