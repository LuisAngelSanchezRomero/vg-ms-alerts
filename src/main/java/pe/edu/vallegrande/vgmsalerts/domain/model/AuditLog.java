package pe.edu.vallegrande.vgmsalerts.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditLog {
    private String id;
    private String actorId;
    private String organizationId;
    private String action;
    private String resourceId;
    private String result;
    private String details;
    private Instant timestamp;
}
