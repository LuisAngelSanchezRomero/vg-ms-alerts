package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.data.mongodb.core.ReactiveMongoTemplate;
import org.springframework.data.mongodb.core.convert.DefaultMongoTypeMapper;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.index.IndexResolver;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.DatabaseSchemaRepositoryPort;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.document.AlertDocument;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;

/**
 * MongoDB persistence hardening adapter for vg-ms-alerts.
 * Disables Spring Data _class type metadata (DB6-B006),
 * initializes document indexes on startup (DB6-B009, DB6-B020, DB6-B022).
 * Legacy data cleanup is an explicit migration, never an implicit startup write.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MongoSchemaPersistenceAdapter implements DatabaseSchemaRepositoryPort {

    private final ReactiveMongoTemplate mongoTemplate;

    @Bean
    public static BeanPostProcessor noTypeKeyMongoConverter() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof MappingMongoConverter converter) {
                    converter.setTypeMapper(new DefaultMongoTypeMapper(null));
                }
                return bean;
            }
        };
    }

    @Override
    public Mono<Void> initializeIndexes() {
        IndexResolver resolver = IndexResolver.create(mongoTemplate.getConverter().getMappingContext());
        return Flux.fromIterable(resolver.resolveIndexFor(AlertDocument.class))
                .flatMap(index -> mongoTemplate.indexOps(AlertDocument.class).ensureIndex(index)
                        .doOnError(ex -> log.warn("[MONGO INIT] Unable to create index {}: {}", index.getIndexKeys(), ex.getMessage())))
                .then()
                .timeout(Duration.ofSeconds(15))
                .doOnSuccess(v -> log.info("[MONGO INIT] MongoDB indexes verified successfully"))
                .onErrorResume(ex -> {
                    log.warn("[MONGO INIT] Incomplete MongoDB initialization: {}", ex.getMessage());
                    return Mono.empty();
                });
    }
}
