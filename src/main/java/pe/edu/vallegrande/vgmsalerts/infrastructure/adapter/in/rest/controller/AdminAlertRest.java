package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ServerWebExchange;
import pe.edu.vallegrande.vgmsalerts.domain.port.in.AlertUseCase;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.AlertResponse;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.mapper.AlertDtoMapper;
import pe.edu.vallegrande.vgmsalerts.infrastructure.security.SecurityConfig;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/admin/alerts")
@RequiredArgsConstructor
@Tag(name = "Alerts Admin", description = "Administration endpoints for alert audit and operations")
public class AdminAlertRest {

    private final AlertUseCase alertUseCase;
    private final AlertDtoMapper alertDtoMapper;

    @GetMapping
    @Operation(summary = "List all alerts (Admin)", description = "Retrieves alerts scoped to admin tenant")
    @ApiResponse(responseCode = "200", description = "List retrieved")
    public Flux<AlertResponse> listAllAlerts(
            @AuthenticationPrincipal Jwt jwt,
            ServerWebExchange exchange) {
        String token = jwt != null ? jwt.getTokenValue() : null;
        String orgId = AlertRest.extractOrganizationId(jwt, exchange);
        List<String> roles = SecurityConfig.extractRolesFromJwt(jwt);
        log.info("Administrative access: listing alerts for tenant: {}", orgId);
        String entityType = jwt != null ? jwt.getClaimAsString("tipoEntidad") : null;
        return alertUseCase.getAlerts(AlertRest.userId(jwt), entityType, orgId, roles, token)
                .map(alertDtoMapper::toResponse);
    }

    @GetMapping("/stats/status/{status}")
    @Operation(summary = "Count alerts by status (Admin)", description = "Global or tenant-scoped alert counter")
    public Mono<ResponseEntity<Long>> countAlerts(
            @PathVariable String status,
            @AuthenticationPrincipal Jwt jwt,
            ServerWebExchange exchange) {
        List<String> roles = SecurityConfig.extractRolesFromJwt(jwt);
        String orgId = AlertRest.extractOrganizationId(jwt, exchange);
        return alertUseCase.countAlertsByStatus(status, null, orgId, roles)
                .map(ResponseEntity::ok);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Physical deletion of alert (Admin)", description = "Permanently removes an alert")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Alert deleted"),
            @ApiResponse(responseCode = "404", description = "Alert not found")
    })
    public Mono<ResponseEntity<Void>> deleteAlert(
            @PathVariable String id,
            @AuthenticationPrincipal Jwt jwt) {
        log.warn("ADMIN UID: {} deleting alert ID: {}", AlertRest.redact(jwt != null ? jwt.getClaimAsString("uid") : "anonymous"), AlertRest.redact(id));
        return alertUseCase.deleteAlert(id, AlertRest.userId(jwt), AlertRest.extractOrganizationId(jwt, null), SecurityConfig.extractRolesFromJwt(jwt))
                .then(Mono.just(ResponseEntity.noContent().<Void>build()));
    }
}

