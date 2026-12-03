package pe.edu.vallegrande.vgmsalerts.infrastructure.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** SEC-012: the deployment file never publishes the service port; it only joins the private gateway network. */
class ComposeExposureTest {

    @Test
    @DisplayName("SEC-012: service has no published ports and joins the private gateway network")
    @SuppressWarnings("unchecked")
    void serviceHasNoPublishedPortsAndOnlyThePrivateNetwork() throws IOException {
        Map<String, Object> compose;
        try (Reader in = Files.newBufferedReader(Path.of("docker-compose.yml"))) {
            compose = new Yaml().load(in);
        }
        Map<String, Map<String, Object>> services = (Map<String, Map<String, Object>>) compose.get("services");
        services.forEach((name, service) -> {
            assertThat(service).as(name + " ports").doesNotContainKey("ports");
            assertThat((List<Object>) service.get("expose")).as(name + " expose").containsExactly("9003");
            assertThat((List<Object>) service.get("networks")).as(name + " networks").containsExactly("vg-network");
        });
        Map<String, Object> network = ((Map<String, Map<String, Object>>) compose.get("networks")).get("vg-network");
        assertThat(network).containsEntry("external", true);
    }
}
