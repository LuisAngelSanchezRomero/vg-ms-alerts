package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.controller;

import lombok.RequiredArgsConstructor;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.vallegrande.vgmsalerts.domain.port.in.AlertUseCase;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.AlertOriginResponse;
import reactor.core.publisher.Mono;

/**
 * Inter-microservice queries (e.g. vg-ms-castigos): origin user only, without evidence or location.
 */
@RestController
@RequestMapping("/internal/alerts")
@RequiredArgsConstructor
public class AlertInternalRest {

    private final AlertUseCase alertUseCase;

    @GetMapping("/{id}")
    @Operation(summary = "Find alert origin", description = "Returns the reporter identifier scoped to the authenticated organization")
    public Mono<ResponseEntity<AlertOriginResponse>> findOrigin(@PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
        return alertUseCase.getAlertReporterUserId(id, AlertRest.extractOrganizationId(jwt, null))
                .map(reporterUserId -> ResponseEntity.ok(new AlertOriginResponse(id, reporterUserId)))
                .defaultIfEmpty(ResponseEntity.notFound().build());
    }
}

