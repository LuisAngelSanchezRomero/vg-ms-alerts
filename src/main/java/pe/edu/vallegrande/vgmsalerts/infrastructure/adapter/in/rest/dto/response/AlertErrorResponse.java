package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AlertErrorResponse {
    private String errorCode;
    private String message;
    private Instant timestamp;

    public AlertErrorResponse(String errorCode, String message) {
        this(errorCode, message, Instant.now());
    }
}

