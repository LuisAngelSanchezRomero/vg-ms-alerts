package pe.edu.vallegrande.vgmsgateway.exception;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ResponseStatusException;

import java.net.ConnectException;
import java.net.UnknownHostException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

@ExtendWith(OutputCaptureExtension.class)
class GatewayExceptionHandlerTest {

    @Test
    void serviceDown_503() {
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,
                GatewayExceptionHandler.resolveStatus(new RuntimeException(new ConnectException("refused"))));
    }

    @Test
    void serviceWithoutDns_503() {
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,
                GatewayExceptionHandler.resolveStatus(new RuntimeException(new UnknownHostException("vg-ms-x"))));
    }

    @Test
    void noRoute_keepsStatus() {
        assertEquals(HttpStatus.NOT_FOUND,
                GatewayExceptionHandler.resolveStatus(new ResponseStatusException(HttpStatus.NOT_FOUND)));
    }

    @Test
    void unknown_500() {
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, GatewayExceptionHandler.resolveStatus(new IllegalStateException()));
    }

    @Test
    void reason_isFixedPerStatus() {
        assertEquals("Not Found", GatewayExceptionHandler.reason(HttpStatus.NOT_FOUND));
    }

    /** STD-074: full cause and stack in the log; SEC-018: no personal data there, nothing technical in the response. */
    @Test
    void serverError_logsMaskedCauseAndAnswersGenericText(CapturedOutput output) {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/auth/admin/users/dni/12345678?token=abc"));
        Exception ex = new IllegalStateException("call failed",
                new IllegalArgumentException("bad uri http://vg-ms-users:9010/dni/87654321?access_token=xyz"));

        new GatewayExceptionHandler().handle(exchange, ex).block();

        assertThat(output.getOut())
                .contains("Gateway error on GET /api/auth/admin/users/dni/***", "java.lang.IllegalStateException: call failed",
                        "java.lang.IllegalArgumentException: bad uri http://vg-ms-users:9010/dni/",
                        "at " + GatewayExceptionHandlerTest.class.getName())
                .doesNotContain("12345678", "87654321", "token=abc", "xyz");
        assertEquals("{\"error\":\"Internal gateway error\",\"message\":\"Internal gateway error\",\"status\":500}",
                exchange.getResponse().getBodyAsString().block());
    }

    @Test
    void clientError_isNotLoggedAsGatewayError(CapturedOutput output) {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/x"));

        new GatewayExceptionHandler().handle(exchange, new ResponseStatusException(HttpStatus.NOT_FOUND, "internal")).block();

        assertThat(output.getOut()).doesNotContain("Gateway error");
        assertThat(exchange.getResponse().getBodyAsString().block()).doesNotContain("internal");
    }
}
