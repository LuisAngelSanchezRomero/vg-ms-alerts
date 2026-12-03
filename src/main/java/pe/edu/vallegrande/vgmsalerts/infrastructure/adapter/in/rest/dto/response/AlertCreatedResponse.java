package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AlertCreatedResponse {
    private AlertResponse alert;
    private String incidentId;
}
