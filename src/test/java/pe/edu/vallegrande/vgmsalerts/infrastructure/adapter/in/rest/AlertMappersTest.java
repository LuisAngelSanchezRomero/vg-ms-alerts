package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsalerts.domain.model.*;
import pe.edu.vallegrande.vgmsalerts.domain.vo.Status;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.*;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.mapper.AlertDtoMapper;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.mapper.AlertPersistenceMapper;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident.mapper.IncidentClientMapper;
import java.util.Arrays;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class AlertMappersTest {
    private AlertDtoMapper rest;
    private AlertPersistenceMapper persistence;
    private IncidentClientMapper incident;
    private Alert alert;
    @BeforeEach void prepare() {
        rest = new AlertDtoMapper(); persistence = new AlertPersistenceMapper(); incident = new IncidentClientMapper();
        alert = Alert.builder().build(); alert.setId("a1"); alert.setReporterUserId("u1"); alert.setOrganizationId("org1");
        alert.setMunicipalityId("org1"); alert.setCode("ALR-1"); alert.setEmergencyType("INCENDIO");
        alert.setStatus("PENDIENTE"); alert.setPriority("ALTA"); alert.setIncidentId("i1"); alert.setUbigeo("150501");
        alert.setIdempotencyKey("key"); alert.setLocation(new Location(-12.0, -76.0, "Calle", "Parque"));
        Evidence e = new Evidence(); e.setType("IMAGE"); e.setUrl("https://example.org/a.jpg"); e.setDescription("foto");
        alert.setEvidence(List.of(e));
    }
    @Test @DisplayName("La persistencia conserva los datos y el ámbito de la alerta")
    void persistenceRoundTrip() {
        var doc = persistence.toDocument(alert); var result = persistence.toDomain(doc);
        assertEquals("org1", result.getOrganizationId()); assertEquals("150501", result.getUbigeo());
        assertEquals("key", result.getIdempotencyKey()); assertEquals("Calle", result.getLocation().getAddress());
        assertEquals("https://example.org/a.jpg", result.getEvidence().get(0).getUrl());
        assertEquals(Status.ACTIVE, result.getRecordStatus());
    }
    @Test @DisplayName("Los mapeadores manejan valores ausentes sin fabricar datos")
    void nullsAndDefaults() {
        assertNull(persistence.toDocument(null)); assertNull(persistence.toDomain(null));
        var empty = Alert.builder().build(); var doc = persistence.toDocument(empty); doc.setStatus(null);
        assertEquals(Status.ACTIVE, persistence.toDomain(doc).getRecordStatus());
        assertNull(rest.toDomain((CreateAlertRequest)null)); assertNull(rest.toDomain((UpdateAlertRequest)null));
        assertNull(rest.toResponse((Alert)null)); assertNull(rest.toDetailResponse(null));
        assertNull(rest.toDomain((LocationRequest)null)); assertNull(rest.toDomain((EvidenceRequest)null));
        assertNull(rest.toResponse((Location)null)); assertNull(rest.toResponse((Evidence)null));
        assertTrue(rest.toDomainEvidences(null).isEmpty()); assertTrue(rest.toResponseEvidences(null).isEmpty());
        assertNull(incident.toIncidentPayload(null)); assertNull(incident.toLocationDto(null));
        assertNull(incident.toEvidenceDto(null)); assertTrue(incident.toEvidenceDtoList(null).isEmpty());
        empty.setEvidence(Arrays.asList((Evidence)null)); assertNull(persistence.toDomain(persistence.toDocument(empty)).getEvidence().get(0));
    }
    @Test @DisplayName("La respuesta REST conserva ubicación y evidencia")
    void responseMapping() {
        var response = rest.toResponse(alert); var detail = rest.toDetailResponse(alert);
        assertEquals("a1", response.getId()); assertEquals("org1", response.getOrganizationId());
        assertEquals(-12.0, response.getLocation().getLatitude()); assertEquals("foto", response.getEvidence().get(0).getDescription());
        assertEquals("i1", detail.getIncidentId()); assertEquals("PENDIENTE", detail.getStatus());
    }
    @Test @DisplayName("La identidad autenticada prevalece sobre el cuerpo de creación")
    void createRequestUsesAuthenticatedTenant() {
        var loc = new LocationRequest(); loc.setLatitude(-12.0); loc.setLongitude(-76.0); loc.setAddress("Calle");
        var evidence = new EvidenceRequest(); evidence.setType("IMAGE"); evidence.setUrl("https://example.org/x");
        var request = new CreateAlertRequest(); request.setReporterUserId("forged"); request.setEmergencyType("INCENDIO");
        request.setLocation(loc); request.setEvidence(List.of(evidence)); request.setStatus("PENDIENTE"); request.setPriority("ALTA"); request.setIdempotencyKey("key");
        Alert result = rest.toDomain(request, "real-user", "real-org");
        assertEquals("real-user", result.getReporterUserId()); assertEquals("real-org", result.getOrganizationId());
        assertEquals("real-org", result.getMunicipalityId()); assertEquals("Calle", result.getLocation().getAddress());
        assertEquals("IMAGE", result.getEvidence().get(0).getType());
        var update = new UpdateAlertRequest(); update.setEmergencyType("SALUD"); update.setLocation(loc); update.setEvidence(List.of(evidence));
        assertEquals("SALUD", rest.toDomain(update).getEmergencyType());
        assertNull(rest.toDomain(null, "user", "org"));
    }
    @Test @DisplayName("El envío a incidentes incluye ubicación, organización y evidencia")
    void incidentMapping() {
        var payload = incident.toIncidentPayload(alert); assertEquals("org1", payload.get("organizationId"));
        assertEquals(-12.0, incident.toLocationDto(alert.getLocation()).getLatitude());
        assertEquals("foto", incident.toEvidenceDtoList(alert.getEvidence()).get(0).getDescription());
    }
}
