package pe.edu.vallegrande.vgmsalerts.infrastructure.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsalerts.domain.port.out.DatabaseSchemaRepositoryPort;

/**
 * Triggers MongoDB index initialization through the outbound schema port once the application is ready.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MongoSchemaInitializer {

    private final DatabaseSchemaRepositoryPort databaseSchemaRepositoryPort;

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        databaseSchemaRepositoryPort.initializeIndexes().subscribe(
                null,
                ex -> log.warn("[MONGO INIT] Error during MongoDB initialization: {}", ex.getMessage()));
    }
}
