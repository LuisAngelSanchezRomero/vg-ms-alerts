package pe.edu.vallegrande.vgmsalerts.infrastructure.persistence;

import org.bson.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.convert.DefaultMongoTypeMapper;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.index.MongoPersistentEntityIndexResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.document.AlertDocument;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.document.LocationDocument;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.MongoSchemaPersistenceAdapter;
import java.time.Instant;
import java.util.Date;
import java.util.stream.StreamSupport;
import static org.junit.jupiter.api.Assertions.*;

class MongoMappingContractTest {
    private MongoMappingContext context() throws Exception {
        var context = new MongoMappingContext();
        context.setSimpleTypeHolder(MongoCustomConversions.create(adapter -> {}).getSimpleTypeHolder());
        context.afterPropertiesSet(); return context;
    }
    @Test @DisplayName("La colección y los índices únicos usan claves parciales por organización")
    void uniqueIndexesArePartial() throws Exception {
        var context = context();
        assertEquals("alerts", context.getRequiredPersistentEntity(AlertDocument.class).getCollection());
        var indexes = StreamSupport.stream(new MongoPersistentEntityIndexResolver(context)
                .resolveIndexFor(AlertDocument.class).spliterator(), false).toList();
        var code = indexes.stream().filter(i -> "alert_org_code_partial_uq".equals(i.getIndexOptions().getString("name"))).findFirst().orElseThrow();
        var key = indexes.stream().filter(i -> "alert_org_idempotency_partial_uq".equals(i.getIndexOptions().getString("name"))).findFirst().orElseThrow();
        assertEquals(true, code.getIndexOptions().getBoolean("unique"));
        assertEquals(new Document("organization_id", 1).append("codigo", 1), code.getIndexKeys());
        assertNotNull(code.getIndexOptions().get("partialFilterExpression"));
        assertNotNull(key.getIndexOptions().get("partialFilterExpression"));
        assertNotEquals(true, code.getIndexOptions().getBoolean("sparse"));
    }
    @Test @DisplayName("Las fechas se guardan como instantes BSON y no se escribe _class")
    void datesAreUtcAndTypeMetadataIsNotWritten() throws Exception {
        var converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context());
        converter.afterPropertiesSet();
        MongoSchemaPersistenceAdapter.noTypeKeyMongoConverter().postProcessAfterInitialization(converter, "converter");
        Instant instant = Instant.parse("2026-11-30T12:34:56Z");
        var alert = new AlertDocument(); alert.setId("id-1"); alert.setCreatedAt(instant); alert.setUpdatedAt(instant);
        alert.setAlertCreatedAt(instant); alert.setLocation(new LocationDocument(-12.0, -76.0, "Calle", "Parque"));
        var bson = new Document(); converter.write(alert, bson);
        assertFalse(bson.containsKey("_class")); assertEquals(Date.from(instant), bson.get("created_at"));
        assertEquals(Date.from(instant), bson.get("creado_en"));
        var restored = converter.read(AlertDocument.class, bson);
        assertEquals(instant, restored.getCreatedAt()); assertEquals(instant, restored.getAlertCreatedAt());
        assertEquals(-12.0, restored.getLocation().getLatitude());
    }
}
