package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.mapper;

import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.model.Evidence;
import pe.edu.vallegrande.vgmsalerts.domain.model.Location;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.CreateAlertRequest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.EvidenceRequest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.LocationRequest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.UpdateAlertRequest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.AlertDetailResponse;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.AlertResponse;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.EvidenceResponse;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.response.LocationResponse;

import java.util.Collections;
import java.util.List;

@Component
public class AlertDtoMapper {

    public Alert toDomain(CreateAlertRequest request) {
        if (request == null) {
            return null;
        }
        Alert alert = new Alert();
        alert.setReporterUserId(request.getReporterUserId());
        alert.setEmergencyType(request.getEmergencyType());
        alert.setLocation(toDomain(request.getLocation()));
        alert.setEvidence(toDomainEvidences(request.getEvidence()));
        alert.setStatus(request.getStatus());
        alert.setPriority(request.getPriority());
        alert.setIdempotencyKey(request.getIdempotencyKey());
        return alert;
    }

    public Alert toDomain(CreateAlertRequest request, String reporterUserId, String organizationId) {
        Alert alert = toDomain(request);
        if (alert != null) {
            alert.setReporterUserId(reporterUserId);
            // SEC-021: Ignore body tenant; organization/municipality is derived strictly from authenticated context
            alert.setOrganizationId(organizationId);
            alert.setMunicipalityId(organizationId);
        }
        return alert;
    }

    public Alert toDomain(UpdateAlertRequest request) {
        if (request == null) {
            return null;
        }
        Alert alert = new Alert();
        alert.setEmergencyType(request.getEmergencyType());
        alert.setLocation(toDomain(request.getLocation()));
        alert.setEvidence(toDomainEvidences(request.getEvidence()));
        alert.setStatus(request.getStatus());
        alert.setPriority(request.getPriority());
        return alert;
    }

    public AlertResponse toResponse(Alert domain) {
        if (domain == null) {
            return null;
        }
        AlertResponse response = new AlertResponse();
        response.setId(domain.getId());
        response.setReporterUserId(domain.getReporterUserId());
        response.setOrganizationId(domain.getOrganizationId());
        response.setCode(domain.getCode());
        response.setEmergencyType(domain.getEmergencyType());
        response.setLocation(toResponse(domain.getLocation()));
        response.setEvidence(toResponseEvidences(domain.getEvidence()));
        response.setStatus(domain.getStatus());
        response.setPriority(domain.getPriority());
        response.setCreatedAt(domain.getCreatedAt());
        response.setUpdatedAt(domain.getUpdatedAt());
        response.setIncidentId(domain.getIncidentId());
        response.setMunicipalityId(domain.getMunicipalityId());
        return response;
    }

    public AlertDetailResponse toDetailResponse(Alert domain) {
        if (domain == null) {
            return null;
        }
        AlertDetailResponse response = new AlertDetailResponse();
        response.setId(domain.getId());
        response.setReporterUserId(domain.getReporterUserId());
        response.setOrganizationId(domain.getOrganizationId());
        response.setCode(domain.getCode());
        response.setEmergencyType(domain.getEmergencyType());
        response.setLocation(toResponse(domain.getLocation()));
        response.setEvidence(toResponseEvidences(domain.getEvidence()));
        response.setStatus(domain.getStatus());
        response.setPriority(domain.getPriority());
        response.setCreatedAt(domain.getCreatedAt());
        response.setUpdatedAt(domain.getUpdatedAt());
        response.setIncidentId(domain.getIncidentId());
        response.setRecordStatus(domain.getRecordStatus());
        return response;
    }

    public Location toDomain(LocationRequest request) {
        if (request == null) {
            return null;
        }
        Location u = new Location();
        u.setLatitude(request.getLatitude());
        u.setLongitude(request.getLongitude());
        u.setAddress(request.getAddress());
        u.setReference(request.getReference());
        return u;
    }

    public LocationResponse toResponse(Location domain) {
        if (domain == null) {
            return null;
        }
        LocationResponse r = new LocationResponse();
        r.setLatitude(domain.getLatitude());
        r.setLongitude(domain.getLongitude());
        r.setAddress(domain.getAddress());
        r.setReference(domain.getReference());
        return r;
    }

    public Evidence toDomain(EvidenceRequest request) {
        if (request == null) {
            return null;
        }
        Evidence e = new Evidence();
        e.setType(request.getType());
        e.setContent(request.getContent());
        e.setUrl(request.getUrl());
        e.setPublicId(request.getPublicId());
        e.setDescription(request.getDescription());
        e.setSourceAlertId(request.getSourceAlertId());
        e.setCreatedAt(request.getCreatedAt());
        return e;
    }

    public List<Evidence> toDomainEvidences(List<EvidenceRequest> requests) {
        if (requests == null) {
            return Collections.emptyList();
        }
        return requests.stream().map(this::toDomain).toList();
    }

    public EvidenceResponse toResponse(Evidence domain) {
        if (domain == null) {
            return null;
        }
        EvidenceResponse r = new EvidenceResponse();
        r.setType(domain.getType());
        r.setContent(domain.getContent());
        r.setUrl(domain.getUrl());
        r.setPublicId(domain.getPublicId());
        r.setDescription(domain.getDescription());
        r.setSourceAlertId(domain.getSourceAlertId());
        r.setCreatedAt(domain.getCreatedAt());
        return r;
    }

    public List<EvidenceResponse> toResponseEvidences(List<Evidence> domains) {
        if (domains == null) {
            return Collections.emptyList();
        }
        return domains.stream().map(this::toResponse).toList();
    }
}

