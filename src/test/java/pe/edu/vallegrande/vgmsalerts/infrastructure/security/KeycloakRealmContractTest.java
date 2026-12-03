package pe.edu.vallegrande.vgmsalerts.infrastructure.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import java.util.stream.StreamSupport;
import static org.junit.jupiter.api.Assertions.*;

class KeycloakRealmContractTest {
    @Test @DisplayName("El cliente de servicio es confidencial y tiene únicamente el rol previsto")
    void alertsServiceAccountHasRestrictedScope() throws Exception {
        JsonNode realm = new ObjectMapper().readTree(Path.of("keycloak/PRS-realm.json").toFile());
        JsonNode client = find(realm.path("clients"), "clientId", "svc-vg-ms-alertas");
        assertFalse(client.path("publicClient").asBoolean(true));
        assertTrue(client.path("serviceAccountsEnabled").asBoolean());
        assertFalse(client.path("standardFlowEnabled").asBoolean(true));
        assertFalse(client.path("directAccessGrantsEnabled").asBoolean(true));
        assertFalse(client.path("fullScopeAllowed").asBoolean(true));
        assertEquals("${SVC_ALERTAS_CLIENT_SECRET}", client.path("secret").asText());
        JsonNode user = find(realm.path("users"), "serviceAccountClientId", "svc-vg-ms-alertas");
        assertEquals(1, user.path("realmRoles").size());
        assertEquals("SVC_ALERTS_READ", user.path("realmRoles").get(0).asText());
        JsonNode mapping = find(realm.path("scopeMappings"), "client", "svc-vg-ms-alertas");
        assertEquals(1, mapping.path("roles").size()); assertEquals("SVC_ALERTS_READ", mapping.path("roles").get(0).asText());
    }
    private static JsonNode find(JsonNode array, String field, String value) {
        return StreamSupport.stream(array.spliterator(), false).filter(node -> value.equals(node.path(field).asText()))
                .findFirst().orElseThrow();
    }
}
