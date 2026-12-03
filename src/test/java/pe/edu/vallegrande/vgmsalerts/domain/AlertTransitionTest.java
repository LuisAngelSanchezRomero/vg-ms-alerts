package pe.edu.vallegrande.vgmsalerts.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsalerts.domain.exception.ConflictException;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.vo.AlertStatus;
import java.time.Instant;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class AlertTransitionTest {
    @Test @DisplayName("Una alerta pendiente se cancela usando el valor compatible con la API")
    void cancelsPendingAlert() {
        var alert = Alert.builder().build(); alert.setStatus("PENDIENTE");
        Instant before = Instant.now(); alert.cancel();
        assertEquals("CANCELADA", alert.getStatus()); assertFalse(alert.getUpdatedAt().isBefore(before));
    }
    @Test @DisplayName("Los estados finales no pueden cancelarse otra vez")
    void rejectsTerminalStates() {
        for (String status : List.of("CANCELADA", "cancelled", "RESUELTA", "ATENDIDA", "attended")) {
            var alert = Alert.builder().build(); alert.setStatus(status);
            assertThrows(ConflictException.class, alert::cancel, status); assertEquals(status, alert.getStatus());
        }
    }
    @Test @DisplayName("Los estados reconocen nombres ingleses y valores existentes")
    void parsesKnownStates() {
        for (AlertStatus status : AlertStatus.values()) {
            assertEquals(status, AlertStatus.fromValue(status.name()).orElseThrow());
            assertEquals(status, AlertStatus.fromValue(status.value().toLowerCase()).orElseThrow());
        }
        assertTrue(AlertStatus.fromValue(null).isEmpty()); assertTrue(AlertStatus.fromValue(" ").isEmpty());
        assertTrue(AlertStatus.fromValue("other").isEmpty()); assertFalse(AlertStatus.PENDING.isResolved());
    }
}
