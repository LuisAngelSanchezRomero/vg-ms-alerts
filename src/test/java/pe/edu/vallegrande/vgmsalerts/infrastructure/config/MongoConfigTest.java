package pe.edu.vallegrande.vgmsalerts.infrastructure.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.DatabaseSchemaRepositoryPort;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.MongoSchemaPersistenceAdapter;
import org.springframework.data.mongodb.core.ReactiveMongoTemplate;
import org.springframework.data.mongodb.core.index.ReactiveIndexOperations;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.index.IndexDefinition;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.document.AlertDocument;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MongoConfigTest {
    private MappingMongoConverter converter() throws Exception {
        var context = new MongoMappingContext();
        context.setSimpleTypeHolder(MongoCustomConversions.create(adapter -> {}).getSimpleTypeHolder());
        context.afterPropertiesSet();
        var converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context);
        converter.afterPropertiesSet(); return converter;
    }
    @Test @DisplayName("Inicializa los índices de alertas sin modificar documentos")
    void createsIndexesWithoutRewritingDocuments() throws Exception {
        var template = mock(ReactiveMongoTemplate.class); var operations = mock(ReactiveIndexOperations.class);
        when(template.getConverter()).thenReturn(converter()); when(template.indexOps(AlertDocument.class)).thenReturn(operations);
        when(operations.ensureIndex(any(IndexDefinition.class))).thenReturn(Mono.just("index"));
        StepVerifier.create(new MongoSchemaPersistenceAdapter(template).initializeIndexes()).verifyComplete();
        verify(operations, atLeastOnce()).ensureIndex(any(IndexDefinition.class));
        verify(template, never()).updateMulti(any(), any(), eq(AlertDocument.class));
    }
    @Test @DisplayName("El fallo al crear un índice no escribe ni elimina documentos")
    void indexFailureIsReportedWithoutDataMutation() throws Exception {
        var template = mock(ReactiveMongoTemplate.class); var operations = mock(ReactiveIndexOperations.class);
        when(template.getConverter()).thenReturn(converter()); when(template.indexOps(AlertDocument.class)).thenReturn(operations);
        when(operations.ensureIndex(any(IndexDefinition.class))).thenReturn(Mono.error(new IllegalStateException("index unavailable")));
        StepVerifier.create(new MongoSchemaPersistenceAdapter(template).initializeIndexes()).verifyComplete();
        verify(operations, atLeastOnce()).ensureIndex(any(IndexDefinition.class));
        verify(template, never()).updateMulti(any(), any(), eq(AlertDocument.class));
    }
    @Test @DisplayName("El posprocesador conserva objetos ajenos a Mongo")
    void ignoresUnrelatedBeans() {
        Object bean = new Object();
        assertSame(bean, MongoSchemaPersistenceAdapter.noTypeKeyMongoConverter().postProcessAfterInitialization(bean, "other"));
    }
    @Test @DisplayName("El inicializador delega la creación de índices al puerto sin propagar errores")
    void initializerDelegatesToSchemaPort() {
        DatabaseSchemaRepositoryPort schemaPort = mock(DatabaseSchemaRepositoryPort.class);
        when(schemaPort.initializeIndexes()).thenReturn(Mono.empty()).thenReturn(Mono.error(new IllegalStateException("unavailable")));
        MongoSchemaInitializer initializer = new MongoSchemaInitializer(schemaPort);
        assertDoesNotThrow(initializer::onApplicationReady);
        assertDoesNotThrow(initializer::onApplicationReady);
        verify(schemaPort, times(2)).initializeIndexes();
    }
}
