package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IncidentEvidenceDto {
    private String type;
    private String content;
    private String url;
    private String publicId;
    private String description;
    private String sourceAlertId;
    private Instant createdAt;
}

