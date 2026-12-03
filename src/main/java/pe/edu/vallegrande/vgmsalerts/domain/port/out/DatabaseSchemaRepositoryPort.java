package pe.edu.vallegrande.vgmsalerts.domain.port.out;

import reactor.core.publisher.Mono;

/**
 * Outbound port for MongoDB schema and index initialization at startup.
 */
public interface DatabaseSchemaRepositoryPort {

    Mono<Void> initializeIndexes();
}
