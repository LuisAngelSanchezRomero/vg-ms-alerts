package pe.edu.vallegrande.vgmsalerts.application.dto.request;

import java.util.List;

public record FilterAlertsRequest(
        String userId,
        String entityType,
        String organizationId,
        List<String> roles,
        int limit,
        boolean globalScope
) {
    public boolean hasAnyScope() {
        return globalScope
                || (userId != null && !userId.isBlank())
                || (organizationId != null && !organizationId.isBlank());
    }
}
