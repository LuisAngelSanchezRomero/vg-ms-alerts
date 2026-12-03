package pe.edu.vallegrande.vgmsalerts.domain.model;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import pe.edu.vallegrande.vgmsalerts.domain.vo.Status;
import pe.edu.vallegrande.vgmsalerts.domain.vo.AlertStatus;
import pe.edu.vallegrande.vgmsalerts.domain.exception.ConflictException;

import java.time.Instant;
import java.util.List;
import java.util.ArrayList;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Alert {

    private String id;

    @JsonProperty("reporterUserId")
    @JsonAlias("emisorUsuarioId")
    private String reporterUserId;

    private String organizationId;

    @JsonProperty("code")
    @JsonAlias("codigo")
    private String code;

    @JsonProperty("emergencyType")
    @JsonAlias("tipoEmergencia")
    private String emergencyType;

    @JsonProperty("location")
    @JsonAlias("ubicacion")
    private Location location;

    @JsonProperty("evidence")
    @JsonAlias({"evidencias", "evidences"})
    private List<Evidence> evidence;

    @JsonProperty("status")
    @JsonAlias("estado")
    private String status;

    @JsonProperty("priority")
    @JsonAlias("prioridad")
    private String priority;

    @JsonProperty("createdAt")
    @JsonAlias("creadoEn")
    private Instant createdAt;

    @JsonProperty("updatedAt")
    @JsonAlias("actualizadoEn")
    private Instant updatedAt;

    @JsonProperty("incidentId")
    @JsonAlias("incidenteId")
    private String incidentId;

    /** Tenant: assigned by ms-incidentes (inherited from responsible entity), never from client. */
    @JsonProperty("municipalityId")
    @JsonAlias("municipalidadId")
    private String municipalityId;

    /** UBIGEO INEI: inherited from incident (never from client). */
    private String ubigeo;

    @JsonProperty("recordStatus")
    @JsonAlias("record_status")
    @Builder.Default
    private Status recordStatus = Status.ACTIVE;

    @JsonProperty("idempotencyKey")
    @JsonAlias({"idempotency_key", "claveIdempotencia"})
    private String idempotencyKey;

    private Long version;

    /** Adds only new evidence and assigns its origin to this alert. */
    public boolean addEvidence(List<Evidence> incoming) {
        if (evidence == null) evidence = new ArrayList<>();
        if (incoming == null) return true;
        List<Evidence> additions = new ArrayList<>();
        for (Evidence item : incoming) {
            if (item == null) continue;
            boolean exists = evidence.stream().filter(java.util.Objects::nonNull).anyMatch(existing ->
                    (item.getUrl() != null && !item.getUrl().isBlank() && item.getUrl().equalsIgnoreCase(existing.getUrl()))
                    || (item.getPublicId() != null && !item.getPublicId().isBlank() && item.getPublicId().equals(existing.getPublicId()))
                    || (item.getContent() != null && !item.getContent().isBlank() && item.getContent().equals(existing.getContent())));
            if (!exists) {
                if (item.getCreatedAt() == null) item.setCreatedAt(Instant.now());
                item.setSourceAlertId(id);
                additions.add(item);
            }
        }
        if (additions.isEmpty()) return false;
        evidence.addAll(additions);
        return true;
    }
    /** Enforces terminal states while keeping the existing serialized status representation. */
    public void cancel() {
        AlertStatus current = AlertStatus.fromValue(status).orElse(null);
        if (current == AlertStatus.CANCELLED) throw new ConflictException("La alerta ya está cancelada");
        if (current != null && current.isResolved()) throw new ConflictException("No se puede cancelar una alerta ya resuelta");
        status = AlertStatus.CANCELLED.value();
        updatedAt = Instant.now();
    }
}

