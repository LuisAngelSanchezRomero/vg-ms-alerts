package pe.edu.vallegrande.vgmsgateway.exception;

import pe.edu.vallegrande.vgmsgateway.filter.RequestAuditFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import org.springframework.web.util.DisconnectedClientHelper;
import reactor.core.publisher.Mono;

import java.net.ConnectException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;

/**
 * The gateway's own errors, with the same body the services use: {@code {error, message, status}}.
 * Service down or slow → 503; no route → 404; anything else → 500 without internal details.
 * Runs before Spring Boot's default handler (order -1).
 */
@Component
@Order(-2)
public class GatewayExceptionHandler implements WebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayExceptionHandler.class);

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        if (exchange.getResponse().isCommitted()) {
            // Too late for a JSON body: the error closes the connection. The SSE streams carry the token in the
            // query (SEC-018): Spring's own log, which prints it, is off (application.yml), and Netty gets the
            // masked copy because it also prints the request URL that Reactor adds to the original.
            if (DisconnectedClientHelper.isClientDisconnectedException(ex)) {
                return Mono.error(ex);
            }
            logError("Gateway error after the response started", exchange, ex);
            return Mono.error(MaskedCauseException.of(ex));
        }
        HttpStatusCode status = resolveStatus(ex);
        String message = status.value() == 503
                ? "Service unavailable. Please try again later."
                : status.is5xxServerError() ? "Internal gateway error" : reason(status);
        if (status.is5xxServerError()) {
            logError("Gateway error", exchange, ex);
        }

        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        byte[] body = ("{\"error\":\"" + escape(message) + "\",\"message\":\"" + escape(message)
                + "\",\"status\":" + status.value() + "}").getBytes(StandardCharsets.UTF_8);
        return exchange.getResponse().writeWith(Mono.just(exchange.getResponse().bufferFactory().wrap(body)));
    }

    /** Full technical cause for the internal log (STD-074), without personal data or secrets (SEC-018). */
    private static void logError(String event, ServerWebExchange exchange, Throwable ex) {
        log.error("{} on {} {} requestId={}", event, exchange.getRequest().getMethod(),
                RequestAuditFilter.resource(exchange),
                exchange.getAttributeOrDefault(RequestAuditFilter.ATTR_REQUEST_ID, "-"),
                MaskedCauseException.of(ex));
    }

    static HttpStatusCode resolveStatus(Throwable ex) {
        if (ex instanceof ResponseStatusException rse) {
            return rse.getStatusCode();
        }
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof ConnectException || t instanceof UnknownHostException || t instanceof TimeoutException) {
                return HttpStatus.SERVICE_UNAVAILABLE;
            }
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }

    /** Fixed text per status: a ResponseStatusException reason may carry internal details. */
    static String reason(HttpStatusCode status) {
        HttpStatus known = HttpStatus.resolve(status.value());
        return known != null ? known.getReasonPhrase() : "Error";
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
