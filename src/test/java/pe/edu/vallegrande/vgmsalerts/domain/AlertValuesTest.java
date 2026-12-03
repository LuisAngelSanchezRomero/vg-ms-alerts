package pe.edu.vallegrande.vgmsalerts.domain;
import org.junit.jupiter.api.*;
import pe.edu.vallegrande.vgmsalerts.domain.vo.*;
import static org.junit.jupiter.api.Assertions.*;
class AlertValuesTest {
    @Test @DisplayName("Los tipos y prioridades aceptan código y etiqueta") void values() {
        for (EmergencyType v: EmergencyType.values()) { assertEquals(v, EmergencyType.fromValue(v.name().toLowerCase())); assertEquals(v,EmergencyType.fromValue(v.getValue())); }
        for (AlertPriority v: AlertPriority.values()) { assertEquals(v, AlertPriority.fromValue(v.name().toLowerCase())); assertEquals(v,AlertPriority.fromValue(v.getValue())); }
        assertNull(EmergencyType.fromValue(null)); assertNull(AlertPriority.fromValue(null));
        assertThrows(IllegalArgumentException.class,() -> EmergencyType.fromValue("otro-invalido")); assertThrows(IllegalArgumentException.class,() -> AlertPriority.fromValue("invalido"));
    }
}
