package pe.edu.vallegrande.vgmsalerts.infrastructure.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.ServerWebExchange;
import pe.edu.vallegrande.vgmsalerts.domain.exception.AuthenticationException;
import pe.edu.vallegrande.vgmsalerts.domain.exception.ConflictException;
import pe.edu.vallegrande.vgmsalerts.domain.exception.ResourceNotFoundException;
import pe.edu.vallegrande.vgmsalerts.domain.exception.UnauthorizedException;
import pe.edu.vallegrande.vgmsalerts.domain.exception.ValidationException;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.AlertApiResponse;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.AlertErrorResponse;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.AlertValidationErrorResponse;
import pe.edu.vallegrande.vgmsalerts.infrastructure.exception.custom.ClientCommunicationException;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GlobalExceptionHandler {

    private static final Pattern INTERNAL_DATA = Pattern.compile(
            "\\b[0-9a-fA-F]{24}\\b|\\d{8,}"
                    + "|\\w+(Exception|Error|Document|Repository|Adapter|Service|Controller|Rest)\\b"
                    + "|\\b[a-z]+\\.[a-z]+\\.\\w|/\\w|vg-ms-"
                    + "|(?i:\\b(mongo\\w*|collection|bson|sql|webclient|https?)\\b)");

    private static String sanitizeMessage(String message, String fallback) {
        if (message == null || message.isBlank() || INTERNAL_DATA.matcher(message).find()) {
            return fallback;
        }
        return message;
    }

    private static final java.util.Set<String> ALLOWED_PUBLIC_FIELDS = java.util.Set.of(
            "reporterUserId", "emisorUsuarioId", "emergencyType", "tipoEmergencia",
            "location", "ubicacion", "latitude", "latitud", "longitude", "longitud",
            "address", "direccion", "reference", "referencia", "evidence", "evidencias",
            "status", "estado", "priority", "prioridad", "idempotencyKey", "claveIdempotencia",
            "code", "codigo", "type", "tipo", "content", "contenido", "url", "description", "descripcion"
    );

    private static String sanitizeFieldName(String field) {
        if (field == null) return "campo";
        int lastDot = field.lastIndexOf('.');
        String leaf = lastDot >= 0 ? field.substring(lastDot + 1) : field;
        return ALLOWED_PUBLIC_FIELDS.contains(leaf) ? leaf : "campo";
    }

    private static String getRequestContext(ServerWebExchange exchange) {
        if (exchange == null || exchange.getRequest() == null) {
            return "unknown";
        }
        var request = exchange.getRequest();
        String method = request.getMethod().name();
        String path = request.getPath().value();
        return method + " " + path;
    }

    @ExceptionHandler(AuthenticationException.class)
    public Mono<ResponseEntity<AlertErrorResponse>> handleAuthenticationException(AuthenticationException ex, ServerWebExchange exchange) {
        String context = getRequestContext(exchange);
        log.warn("Autenticación requerida en [{}] tipo={}", context, ex.getClass().getSimpleName());
        return Mono.just(ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new AlertErrorResponse("UNAUTHORIZED", "Autenticación requerida para acceder a este recurso")));
    }

    @ExceptionHandler({
            ResourceNotFoundException.class,
            UnauthorizedException.class,
            ConflictException.class,
            ClientCommunicationException.class
    })
    public Mono<ResponseEntity<AlertErrorResponse>> handleDomainAndClientExceptions(RuntimeException ex, ServerWebExchange exchange) {
        String context = getRequestContext(exchange);
        if (ex instanceof ResourceNotFoundException) {
            log.warn("Recurso no encontrado en [{}] tipo={}", context, ex.getClass().getSimpleName());
            return Mono.just(ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new AlertErrorResponse("RESOURCE_NOT_FOUND", "El recurso solicitado no fue encontrado")));
        } else if (ex instanceof UnauthorizedException) {
            log.warn("Acceso denegado en [{}] tipo={}", context, ex.getClass().getSimpleName());
            return Mono.just(ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new AlertErrorResponse("FORBIDDEN", "No cuenta con los permisos necesarios para realizar esta acción")));
        } else if (ex instanceof ConflictException) {
            log.warn("Conflicto de estado en [{}] tipo={}", context, ex.getClass().getSimpleName());
            return Mono.just(ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new AlertErrorResponse("CONFLICT", "Conflicto con el estado actual del recurso")));
        } else {
            log.error("Fallo de comunicación con servicio dependiente en [{}] tipo={}", context, ex.getClass().getSimpleName());
            return Mono.just(ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(new AlertErrorResponse("BAD_GATEWAY", "Error de comunicación con servicio externo")));
        }
    }

    @ExceptionHandler({ValidationException.class, IllegalArgumentException.class})
    public Mono<ResponseEntity<AlertApiResponse<String>>> handleValidationAndBadRequest(RuntimeException ex, ServerWebExchange exchange) {
        String context = getRequestContext(exchange);
        log.warn("Error de validación o solicitud inválida en [{}] tipo={}", context, ex.getClass().getSimpleName());
        if (ex instanceof ValidationException) {
            String safeMessage = "Datos de validación incorrectos";
            return Mono.just(ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                    .body(AlertApiResponse.error(safeMessage)));
        } else {
            String safeMessage = "Solicitud inválida o parámetros incorrectos";
            return Mono.just(ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(AlertApiResponse.error(safeMessage)));
        }
    }

    @ExceptionHandler(WebExchangeBindException.class)
    public Mono<ResponseEntity<AlertApiResponse<List<AlertValidationErrorResponse>>>> handleWebExchangeBindException(
            WebExchangeBindException ex, ServerWebExchange exchange) {
        String context = getRequestContext(exchange);
        log.warn("Error de validación en datos de entrada en [{}] errores={}", context, ex.getBindingResult().getErrorCount());
        List<AlertValidationErrorResponse> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(fieldError -> new AlertValidationErrorResponse(
                        sanitizeFieldName(fieldError.getField()),
                        sanitizeMessage(fieldError.getDefaultMessage(), "Valor inválido para el campo")))
                .collect(Collectors.toList());

        return Mono.just(ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(new AlertApiResponse<>(false, errors, "Datos de entrada inválidos", Instant.now())));
    }

    @ExceptionHandler(Exception.class)
    public Mono<ResponseEntity<AlertErrorResponse>> handleGeneralException(Exception ex, ServerWebExchange exchange) {
        String context = getRequestContext(exchange);
        // STD-074: Registrar causa técnica completa internamente para diagnóstico; respuesta genérica al cliente
        log.error("Error no controlado en el servidor en [{}]", context, ex);
        return Mono.just(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new AlertErrorResponse("INTERNAL_SERVER_ERROR", "Ha ocurrido un error interno en el servidor")));
    }
}

