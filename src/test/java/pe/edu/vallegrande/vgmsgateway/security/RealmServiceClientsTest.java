package pe.edu.vallegrande.vgmsgateway.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.json.JsonParserFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * With fullScopeAllowed=false a service token carries only the roles that are also in the client's scopeMappings:
 * without that entry it has none and every receiver answers 403. apply-service-clients.sh applies this same file.
 */
@DisplayName("SEC-003: cada cliente svc-* restringido mapea exactamente los roles de su cuenta")
class RealmServiceClientsTest {

    @Test
    @SuppressWarnings("unchecked")
    void restrictedClientsMapTheRolesOfTheirServiceAccount() throws IOException {
        Map<String, Object> realm = JsonParserFactory.getJsonParser()
                .parseMap(Files.readString(Path.of("keycloak/realm/PRS-realm.json")));
        List<Map<String, Object>> clients = (List<Map<String, Object>>) realm.get("clients");
        List<Map<String, Object>> users = (List<Map<String, Object>>) realm.get("users");
        List<Map<String, Object>> mappings = (List<Map<String, Object>>) realm.get("scopeMappings");

        Map<String, Set<String>> held = new TreeMap<>();
        Map<String, Set<String>> mapped = new TreeMap<>();
        for (Map<String, Object> client : clients) {
            String id = (String) client.get("clientId");
            if (id.startsWith("svc-") && Boolean.FALSE.equals(client.get("fullScopeAllowed"))) {
                held.put(id, roles(users, "serviceAccountClientId", id, "realmRoles"));
                mapped.put(id, roles(mappings, "client", id, "roles"));
            }
        }

        assertFalse(held.isEmpty(), "no restricted svc-* client found");
        assertEquals(held, mapped);
    }

    @SuppressWarnings("unchecked")
    private static Set<String> roles(List<Map<String, Object>> entries, String key, String clientId, String field) {
        Set<String> roles = new TreeSet<>();
        entries.stream().filter(entry -> clientId.equals(entry.get(key)))
                .forEach(entry -> roles.addAll((List<String>) entry.get(field)));
        return roles;
    }
}
