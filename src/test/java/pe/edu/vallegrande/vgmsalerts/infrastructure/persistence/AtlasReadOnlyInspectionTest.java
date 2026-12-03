package pe.edu.vallegrande.vgmsalerts.infrastructure.persistence;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.reactivestreams.client.MongoClients;
import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

/** Read-only inspection; enabled explicitly and never prints connection credentials or documents. */
@EnabledIfEnvironmentVariable(named = "ALERTS_INSPECT_ATLAS", matches = "true")
class AtlasReadOnlyInspectionTest {
    @Test void inspectAlertsDatabaseWithoutWrites() {
        String uri = System.getenv("ALERTS_INSPECT_URI");
        assertNotNull(uri, "ALERTS_INSPECT_URI is required");
        var settings = MongoClientSettings.builder().applyConnectionString(new ConnectionString(uri))
            .applyToClusterSettings(c -> c.serverSelectionTimeout(40, TimeUnit.SECONDS)).build();
        try (var client = MongoClients.create(settings)) {
            var db = client.getDatabase("db_alerts");
            var names = Flux.from(db.listCollectionNames()).collectList().block(Duration.ofSeconds(50));
            assertNotNull(names);
            System.out.println("INSPECT database=db_alerts collection_names=" + names);
            for (String name : new String[] {"alerts", "alertas", "audit_logs"}) {
                if (!names.contains(name)) continue;
                var collection = db.getCollection(name);
                long total = Mono.from(collection.countDocuments()).block(Duration.ofSeconds(20));
                long legacy = Mono.from(collection.countDocuments(new Document("_class", new Document("$exists", true)))).block(Duration.ofSeconds(20));
                var indexes = Flux.from(collection.listIndexes()).map(d -> new Document("name", d.getString("name"))
                    .append("key", d.get("key")).append("unique", d.get("unique"))
                    .append("partialFilterExpression", d.get("partialFilterExpression"))).collectList().block(Duration.ofSeconds(20));
                var metadata = Flux.from(db.listCollections().filter(new Document("name", name))).next().block(Duration.ofSeconds(20));
                var options = metadata == null ? null : metadata.get("options", Document.class);
                System.out.println("INSPECT collection=" + name + " count=" + total + " legacy_class=" + legacy);
                System.out.println("INSPECT indexes=" + indexes);
                System.out.println("INSPECT validation=" + (options == null ? "{}" : options.toJson()));
            }
        } catch (Exception ex) {
            fail("Atlas read-only inspection failed: " + ex.getClass().getSimpleName());
        }
    }
}
