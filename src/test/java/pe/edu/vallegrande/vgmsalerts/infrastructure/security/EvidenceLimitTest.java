package pe.edu.vallegrande.vgmsalerts.infrastructure.security;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.CreateAlertRequest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.UpdateAlertRequest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.dto.request.EvidenceRequest;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertTrue;

class EvidenceLimitTest {
    @Test
    void rejectsMoreThanTenEvidenceItemsOnCreateAndUpdate() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var evidence = Collections.nCopies(11, new EvidenceRequest());
            var create = new CreateAlertRequest();
            create.setEvidence(evidence);
            var update = new UpdateAlertRequest();
            update.setEvidence(evidence);
            assertTrue(validator.validate(create).stream().anyMatch(v -> v.getPropertyPath().toString().equals("evidence")));
            assertTrue(validator.validate(update).stream().anyMatch(v -> v.getPropertyPath().toString().equals("evidence")));
        }
    }
    @Test
    void validatesEvidenceUrlAndTimestamp() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var evidence = new EvidenceRequest();
            evidence.setType("FOTO");
            evidence.setUrl("javascript:alert(1)");
            evidence.setCreatedAt(java.time.Instant.now().plusSeconds(3600));
            var violations = validator.validate(evidence);
            assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("url")));
            assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().equals("createdAt")));
            evidence.setUrl("https://example.org/photo.jpg");
            evidence.setCreatedAt(java.time.Instant.now().minusSeconds(1));
            assertTrue(validator.validate(evidence).isEmpty());
        }
    }
}
