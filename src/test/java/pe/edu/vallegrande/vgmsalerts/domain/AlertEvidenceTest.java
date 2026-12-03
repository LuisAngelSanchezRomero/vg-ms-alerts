package pe.edu.vallegrande.vgmsalerts.domain;

import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.model.Evidence;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class AlertEvidenceTest {
    @Test void addsEvidenceWithOriginAndRejectsExistingUrl() {
        Alert alert = Alert.builder().build();
        alert.setId("a1");
        Evidence first = new Evidence();
        first.setUrl("https://example.com/photo");
        assertTrue(alert.addEvidence(List.of(first)));
        assertEquals("a1", first.getSourceAlertId());
        assertNotNull(first.getCreatedAt());
        Evidence duplicate = new Evidence();
        duplicate.setUrl("https://example.com/PHOTO");
        assertFalse(alert.addEvidence(List.of(duplicate)));
        assertEquals(1, alert.getEvidence().size());
    }
}