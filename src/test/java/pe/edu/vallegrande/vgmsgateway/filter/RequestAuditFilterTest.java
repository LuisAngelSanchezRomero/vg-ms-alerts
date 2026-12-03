package pe.edu.vallegrande.vgmsgateway.filter;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class RequestAuditFilterTest {

    private final RequestAuditFilter filter = new RequestAuditFilter();

    /** Returns the id the service saw (forwarded header) and checks it matches the response. */
    private String run(MockServerHttpRequest request) {
        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        AtomicReference<ServerWebExchange> downstream = new AtomicReference<>();
        filter.filter(exchange, ex -> { downstream.set(ex); return Mono.empty(); }).block();
        String forwarded = downstream.get().getRequest().getHeaders().getFirst(RequestAuditFilter.HDR_REQUEST_ID);
        assertThat(exchange.getResponse().getHeaders().getFirst(RequestAuditFilter.HDR_REQUEST_ID)).isEqualTo(forwarded);
        return forwarded;
    }

    @Test
    void generatesIdWhenMissing() {
        assertThat(run(MockServerHttpRequest.get("/api/x").build())).matches("[0-9a-f-]{36}");
    }

    @Test
    void keepsValidClientId() {
        assertThat(run(MockServerHttpRequest.post("/api/x").header(RequestAuditFilter.HDR_REQUEST_ID, "abc-12345").build()))
                .isEqualTo("abc-12345");
    }

    @Test
    void replacesInvalidId() {
        assertThat(run(MockServerHttpRequest.get("/api/x").header(RequestAuditFilter.HDR_REQUEST_ID, "x\nforged log").build()))
                .matches("[0-9a-f-]{36}");
    }

    /** SEC-018: no DNI, RUC or device push token in the audit line; the other ids stay whole (SEC-019). */
    @ParameterizedTest
    @CsvSource({
            "/api/auth/admin/users/dni/12345678, /api/auth/admin/users/dni/***",
            "/api/auth/admin/users/dni/1234567x, /api/auth/admin/users/dni/***",
            "/api/entities/ruc/10123456781, /api/entities/ruc/***",
            "/api/v1/notifications/devices/fcm:abc-123, /api/v1/notifications/devices/***",
            "/api/x/12345678/y, /api/x/***/y",
            "/api/municipalities/64b0000000000000000000a1, /api/municipalities/64b0000000000000000000a1",
            "/api/municipalities/640000000000000000000001, /api/municipalities/640000000000000000000001"
    })
    void masksSensitivePathSegments(String path, String logged, CapturedOutput output) {
        run(MockServerHttpRequest.delete(path).build());

        assertThat(output.getOut()).contains(" path=" + logged + " status=");
    }
}
