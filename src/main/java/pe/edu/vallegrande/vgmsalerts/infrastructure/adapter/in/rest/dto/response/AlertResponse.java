package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AlertResponse {
    private String id;

    @JsonProperty("reporterUserId") @JsonAlias("emisorUsuarioId")
    private String reporterUserId;

    private String organizationId;

    @JsonProperty("code") @JsonAlias("codigo")
    private String code;

    @JsonProperty("emergencyType") @JsonAlias("tipoEmergencia")
    private String emergencyType;

    @JsonProperty("location") @JsonAlias("ubicacion")
    private LocationResponse location;

    @JsonProperty("evidence") @JsonAlias("evidencias")
    private List<EvidenceResponse> evidence;

    @JsonProperty("status") @JsonAlias("estado")
    private String status;

    @JsonProperty("priority") @JsonAlias("prioridad")
    private String priority;

    @JsonProperty("createdAt") @JsonAlias("creadoEn")
    private Instant createdAt;

    @JsonProperty("updatedAt") @JsonAlias("actualizadoEn")
    private Instant updatedAt;

    @JsonProperty("incidentId") @JsonAlias("incidenteId")
    private String incidentId;

    @JsonProperty("municipalityId") @JsonAlias("municipalidadId")
    private String municipalityId;
}

