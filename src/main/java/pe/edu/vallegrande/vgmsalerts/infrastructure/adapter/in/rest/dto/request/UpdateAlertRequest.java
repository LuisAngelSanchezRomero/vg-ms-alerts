package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateAlertRequest {

    @Pattern(regexp = "^(?i)(ACCIDENTE_TRANSITO|INCENDIO|SALUD|ROBO|VIOLENCIA|SEGURIDAD|DESASTRE_NATURAL|EMERGENCIA_MEDICA|EXPLOSION|PANICO|MEDICA|VIOLENCIA_GENERO|OTRO)$", message = "Tipo de emergencia no admitido")
    @Size(max = 50, message = "El tipo de emergencia no puede exceder 50 caracteres")
    @JsonProperty("emergencyType") @JsonAlias("tipoEmergencia")
    private String emergencyType;

    @Valid
    @JsonProperty("location") @JsonAlias("ubicacion")
    private LocationRequest location;

    @Size(max = 10, message = "No se pueden adjuntar más de 10 evidencias por solicitud")
    @Valid
    @JsonProperty("evidence") @JsonAlias("evidencias")
    private List<@Valid EvidenceRequest> evidence;

    @Pattern(regexp = "^(?i)(PENDIENTE|EN_PROCESO|ATENDIDA|DESCARTADA|CANCELADA|RESUELTA|PENDING|IN_PROCESS|ATTENDED|DISCARDED|CANCELLED)$", message = "Estado no admitido")
    @Size(max = 30, message = "El estado no puede exceder 30 caracteres")
    @JsonProperty("status") @JsonAlias("estado")
    private String status;

    @Pattern(regexp = "^(?i)(BAJA|MEDIA|ALTA|CRITICA)$", message = "Prioridad no admitida")
    @Size(max = 20, message = "La prioridad no puede exceder 20 caracteres")
    @JsonProperty("priority") @JsonAlias("prioridad")
    private String priority;
}

