package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident.mapper;

import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.model.Evidence;
import pe.edu.vallegrande.vgmsalerts.domain.model.Location;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident.dto.IncidentEvidenceDto;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident.dto.IncidentLocationDto;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
public class IncidentClientMapper {

    public Map<String, Object> toIncidentPayload(Alert alert) {
        if (alert == null) return null;
        Map<String, Object> body = new HashMap<>();
        body.put("id", alert.getId());
        body.put("reporterUserId", alert.getReporterUserId());
        body.put("emergencyType", alert.getEmergencyType());
        body.put("location", toLocationDto(alert.getLocation()));
        body.put("priority", alert.getPriority());
        body.put("code", alert.getCode());
        body.put("organizationId", alert.getOrganizationId());
        body.put("evidence", toEvidenceDtoList(alert.getEvidence()));
        return body;
    }

    public IncidentLocationDto toLocationDto(Location location) {
        if (location == null) return null;
        Double lat = location.getLatitude() != null ? location.getLatitude() : location.getLat();
        Double lng = location.getLongitude() != null ? location.getLongitude() : location.getLng();
        return IncidentLocationDto.builder()
                .lat(lat)
                .lng(lng)
                .latitude(lat)
                .longitude(lng)
                .address(location.getAddress())
                .reference(location.getReference())
                .build();
    }

    public IncidentEvidenceDto toEvidenceDto(Evidence evidence) {
        if (evidence == null) return null;
        return IncidentEvidenceDto.builder()
                .type(evidence.getType())
                .content(evidence.getContent())
                .url(evidence.getUrl())
                .publicId(evidence.getPublicId())
                .description(evidence.getDescription())
                .sourceAlertId(evidence.getSourceAlertId())
                .createdAt(evidence.getCreatedAt())
                .build();
    }

    public List<IncidentEvidenceDto> toEvidenceDtoList(List<Evidence> evidences) {
        if (evidences == null) return Collections.emptyList();
        return evidences.stream().map(this::toEvidenceDto).toList();
    }
}

