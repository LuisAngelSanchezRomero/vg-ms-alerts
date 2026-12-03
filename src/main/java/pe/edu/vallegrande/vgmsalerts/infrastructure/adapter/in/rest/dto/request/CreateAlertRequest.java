package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateAlertRequest {

    @Size(max = 50, message = "El identificador del emisor no puede exceder 50 caracteres")
    @JsonProperty("reporterUserId") @JsonAlias("emisorUsuarioId")
    private String reporterUserId;

    @NotBlank(message = "El tipo de emergencia es obligatorio")
    @Size(max = 50, message = "El tipo de emergencia no puede exceder 50 caracteres")
    @Pattern(regexp = "^(?i)(ACCIDENTE_TRANSITO|INCENDIO|SALUD|ROBO|VIOLENCIA|SEGURIDAD|DESASTRE_NATURAL|EMERGENCIA_MEDICA|EXPLOSION|PANICO|MEDICA|VIOLENCIA_GENERO|OTRO)$", message = "Tipo de emergencia no admitido")
    @JsonProperty("emergencyType") @JsonAlias("tipoEmergencia")
    private String emergencyType;

    @NotNull(message = "La ubicación es obligatoria")
    @Valid
    @JsonProperty("location") @JsonAlias("ubicacion")
    private LocationRequest location;

    @Size(max = 10, message = "No se pueden adjuntar más de 10 evidencias por solicitud")
    @Valid
    @JsonProperty("evidence") @JsonAlias("evidencias")
    private List<@Valid EvidenceRequest> evidence;

    @Size(max = 30, message = "El estado no puede exceder 30 caracteres")
    @Pattern(regexp = "^(?i)(PENDIENTE|EN_PROCESO|ATENDIDA|DESCARTADA|CANCELADA|RESUELTA|PENDING|IN_PROCESS|ATTENDED|DISCARDED|CANCELLED)$", message = "Estado no admitido")
    @JsonProperty("status") @JsonAlias("estado")
    private String status = "PENDIENTE";

    @Size(max = 20, message = "La prioridad no puede exceder 20 caracteres")
    @Pattern(regexp = "^(?i)(BAJA|MEDIA|ALTA|CRITICA)$", message = "Prioridad no admitida")
    @JsonProperty("priority") @JsonAlias("prioridad")
    private String priority = "MEDIA";

    @Size(max = 100, message = "La clave de idempotencia no puede exceder 100 caracteres")
    @JsonProperty("idempotencyKey") @JsonAlias({"idempotency_key", "claveIdempotencia"})
    private String idempotencyKey;
}

