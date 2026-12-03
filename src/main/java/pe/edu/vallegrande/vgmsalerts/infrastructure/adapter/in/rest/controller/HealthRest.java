package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.vallegrande.vgmsalerts.domain.port.in.AlertUseCase;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/health")
@RequiredArgsConstructor
@Tag(name = "Health", description = "Service health endpoints")
public class HealthRest {

    private final AlertUseCase alertUseCase;

    @GetMapping
    @Operation(summary = "Verify service status", description = "Verifies that the microservice is operating normally")
    public Mono<Map<String, Object>> health() {
        Map<String, Object> health = new HashMap<>();
        health.put("status", "UP");
        health.put("service", "vg-ms-alertas");
        health.put("timestamp", LocalDateTime.now());
        health.put("version", "1.0.0");

        return Mono.just(health);
    }

    @GetMapping("/database")
    @Operation(summary = "Verify database connection", description = "Verifies connectivity with data storage")
    public Mono<Map<String, Object>> databaseHealth() {
        List<String> systemRoles = List.of("SUPER_ADMIN");

        return alertUseCase.countAlertsByStatus("PENDIENTE", null, systemRoles)
                .map(count -> {
                    Map<String, Object> dbHealth = new HashMap<>();
                    dbHealth.put("status", "UP");
                    dbHealth.put("timestamp", LocalDateTime.now());
                    dbHealth.put("pendingAlerts", count);
                    return dbHealth;
                })
                .onErrorReturn(createErrorResponse());
    }

    private Map<String, Object> createErrorResponse() {
        Map<String, Object> errorResponse = new HashMap<>();
        errorResponse.put("status", "DOWN");
        errorResponse.put("timestamp", LocalDateTime.now());
        errorResponse.put("message", "Persistence service temporarily unavailable");
        return errorResponse;
    }
}

