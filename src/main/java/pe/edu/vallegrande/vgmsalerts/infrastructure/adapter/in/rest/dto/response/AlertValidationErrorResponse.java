package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AlertValidationErrorResponse {
    private String field;
    private String message;
}

