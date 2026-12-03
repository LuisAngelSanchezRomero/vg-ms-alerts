package pe.edu.vallegrande.vgmsalerts.infrastructure.architecture;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.AlertRepositoryPort;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.AuditLogRepositoryPort;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.DatabaseSchemaRepositoryPort;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.IncidentClientPort;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident.IncidentClientAdapter;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.AlertPersistenceAdapter;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.AuditLogPersistenceAdapter;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.MongoSchemaPersistenceAdapter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;

class ArchitectureContractTest {
    private static final Path ROOT = Path.of("src/main/java/pe/edu/vallegrande/vgmsalerts");

    @Test @DisplayName("La inicialización de esquema Mongo reside en el adaptador de persistencia sin subpaquete config")
    void mongoSchemaAdapterFollowsPersistencePackageStandard() throws IOException {
        assertEquals("pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb",
                MongoSchemaPersistenceAdapter.class.getPackageName());
        assertFalse(Files.exists(ROOT.resolve("infrastructure/adapter/out/persistence/mongodb/config")));
        String initializerSource = Files.readString(ROOT.resolve("infrastructure/config/MongoSchemaInitializer.java"));
        assertFalse(initializerSource.contains("org.springframework.data.mongodb"));
    }

    @Test @DisplayName("Los adaptadores de salida implementan los puertos del dominio")
    void outgoingAdaptersImplementPorts() {
        assertTrue(AlertRepositoryPort.class.isAssignableFrom(AlertPersistenceAdapter.class));
        assertTrue(AuditLogRepositoryPort.class.isAssignableFrom(AuditLogPersistenceAdapter.class));
        assertTrue(DatabaseSchemaRepositoryPort.class.isAssignableFrom(MongoSchemaPersistenceAdapter.class));
        assertTrue(IncidentClientPort.class.isAssignableFrom(IncidentClientAdapter.class));
        assertTrue(AlertPersistenceAdapter.class.getSimpleName().endsWith("PersistenceAdapter"));
        assertTrue(AuditLogPersistenceAdapter.class.getSimpleName().endsWith("PersistenceAdapter"));
        assertTrue(MongoSchemaPersistenceAdapter.class.getSimpleName().endsWith("PersistenceAdapter"));
    }

    @Test @DisplayName("Dominio y aplicación no importan infraestructura")
    void innerLayersDoNotImportInfrastructure() throws IOException {
        for (String layer : List.of("domain", "application")) {
            try (Stream<Path> paths = Files.walk(ROOT.resolve(layer))) {
                for (Path file : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
                    String source = Files.readString(file);
                    assertFalse(source.matches("(?s).*\\bimport\\s+(?:static\\s+)?pe\\.edu\\.vallegrande\\.vgmsalerts\\.infrastructure\\..*"),
                            () -> "Importación de infraestructura en " + file);
                }
            }
        }
    }

    @Test @DisplayName("Identificador del vínculo de incidente usa nombre en inglés")
    void incidentAdapterUsesEnglishIdentifier() throws IOException {
        String source = Files.readString(ROOT.resolve("infrastructure/adapter/out/client/incident/IncidentClientAdapter.java"));
        assertFalse(source.matches("(?s).*\\bvinculo\\b.*"));
    }
}
