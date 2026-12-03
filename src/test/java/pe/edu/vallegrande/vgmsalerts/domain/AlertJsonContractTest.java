package pe.edu.vallegrande.vgmsalerts.domain;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class AlertJsonContractTest {

    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

    @Test
    @SuppressWarnings("unchecked")
    void serializesEnglishNames() throws Exception {
        Alert a = mapper.readValue("""
                {"reporterUserId":"u1","emergencyType":"INCENDIO","status":"PENDIENTE","priority":"ALTA",
                 "location":{"latitude":-13.07,"longitude":-76.38}}""", Alert.class);

        Map<String, Object> json = mapper.readValue(mapper.writeValueAsString(a), Map.class);

        assertEquals("PENDIENTE", json.get("status"));
        assertEquals("ACTIVE", json.get("recordStatus"));
        assertEquals(-13.07, ((Map<String, Object>) json.get("location")).get("latitude"));
        assertFalse(json.containsKey("estado"));
    }

    @Test
    void acceptsLegacySpanishAndOldMobileLocation() throws Exception {
        Alert a = mapper.readValue("""
                {"emisorUsuarioId":"u1","tipoEmergencia":"ROBO","estado":"PENDIENTE",
                 "ubicacion":{"lat":-13.07,"lng":-76.38}}""", Alert.class);

        assertEquals("u1", a.getReporterUserId());
        assertEquals("PENDIENTE", a.getStatus());
        assertEquals(-76.38, a.getLocation().getLongitude());
    }
}

