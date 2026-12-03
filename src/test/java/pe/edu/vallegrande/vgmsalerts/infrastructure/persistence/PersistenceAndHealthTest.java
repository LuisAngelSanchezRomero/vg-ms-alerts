package pe.edu.vallegrande.vgmsalerts.infrastructure.persistence;
import org.junit.jupiter.api.*;
import pe.edu.vallegrande.vgmsalerts.domain.model.*;
import pe.edu.vallegrande.vgmsalerts.domain.port.in.AlertUseCase;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.controller.HealthRest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.*;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.document.*;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.mapper.AlertPersistenceMapper;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.persistence.mongodb.repository.*;
import reactor.core.publisher.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PersistenceAndHealthTest {
    AlertRepository repository; AlertPersistenceAdapter adapter; AlertDocument document;
    @BeforeEach void setup() { repository=mock(AlertRepository.class); adapter=new AlertPersistenceAdapter(repository,new AlertPersistenceMapper()); document=new AlertDocument(); document.setId("a1"); document.setOrganizationId("o1"); }
    @Test @DisplayName("Persistir, leer y borrar preserva la organización") void persistenceOperations() {
        when(repository.save(any(AlertDocument.class))).thenAnswer(i -> Mono.just(i.getArgument(0)));
        var alert=new Alert(); alert.setId("a1"); alert.setOrganizationId("o1"); assertEquals("o1",adapter.save(alert).block().getOrganizationId());
        when(repository.findById("a1")).thenReturn(Mono.just(document)); assertEquals("a1",adapter.findById("a1").block().getId());
        when(repository.findByIdAndOrganizationId("a1","o1")).thenReturn(Mono.just(document)); assertEquals("o1",adapter.findByIdAndOrganizationId("a1","o1").block().getOrganizationId());
        when(repository.findByOrganizationIdAndIdempotencyKey("o1","k")).thenReturn(Mono.just(document)); assertEquals("a1",adapter.findByOrganizationIdAndIdempotencyKey("o1","k").block().getId());
        when(repository.deleteByIdAndOrganizationId("a1","o1")).thenReturn(Mono.empty()); adapter.deleteByIdAndOrganizationId("a1","o1").block(); verify(repository).deleteByIdAndOrganizationId("a1","o1");
    }
    @Test @DisplayName("Los filtros de persistencia delegan el ámbito y devuelven alertas") void persistenceFilters() {
        Flux<AlertDocument> items=Flux.just(document);
        when(repository.findAll()).thenReturn(items); when(repository.findByReporterUserId("u")).thenReturn(items);
        when(repository.findByOrganizationIdAndReporterUserId("o","u")).thenReturn(items); when(repository.findByEmergencyType("E")).thenReturn(items);
        when(repository.findByOrganizationIdAndEmergencyType("o","E")).thenReturn(items); when(repository.findByAlertStatus("S")).thenReturn(items);
        when(repository.findByPriority("P")).thenReturn(items); when(repository.findByOrganizationIdAndPriority("o","P")).thenReturn(items);
        when(repository.findByOrganizationId("o")).thenReturn(items); when(repository.findByOrganizationIdAndAlertStatus("o","S")).thenReturn(items);
        when(repository.countByAlertStatus("S")).thenReturn(Mono.just(1L)); when(repository.countByOrganizationIdAndAlertStatus("o","S")).thenReturn(Mono.just(1L));
        assertEquals("a1",adapter.findAll().blockFirst().getId()); assertEquals("a1",adapter.findByReporterUserId("u").blockFirst().getId());
        assertEquals("a1",adapter.findByOrganizationIdAndReporterUserId("o","u").blockFirst().getId()); assertNotNull(adapter.findByEmergencyType("E").blockFirst());
        assertNotNull(adapter.findByOrganizationIdAndEmergencyType("o","E").blockFirst()); assertNotNull(adapter.findByStatus("S").blockFirst());
        assertNotNull(adapter.findByPriority("P").blockFirst()); assertNotNull(adapter.findByOrganizationIdAndPriority("o","P").blockFirst());
        assertNotNull(adapter.findByOrganizationId("o").blockFirst()); assertNotNull(adapter.findByOrganizationIdAndStatus("o","S").blockFirst());
        assertEquals(1L,adapter.countByStatus("S").block()); assertEquals(1L,adapter.countByOrganizationIdAndStatus("o","S").block());
    }
    @Test @DisplayName("Auditoría normaliza identidad y resultado y conserva el registro") void auditRecord() {
        var repo=mock(AuditLogRepository.class); var audit=new AuditLogPersistenceAdapter(repo);
        assertNull(audit.record(null).block()); when(repo.save(any(AuditLogDocument.class))).thenAnswer(i -> Mono.just(i.getArgument(0)));
        var entry=AuditLog.builder().actorId(" ").organizationId(" org ").action(" CREATE ").resourceId(" id ").result(" failed ").build();
        assertEquals("FAILED",audit.record(entry).block().getResult()); assertNotNull(entry.getTimestamp());
        verify(repo).save(argThat(d -> d.getActorId().equals("anonymous") && d.getOrganizationId().equals("org") && d.getAction().equals("CREATE")));
        var defaults=new AuditLog(); assertEquals("SUCCESS",audit.record(defaults).block().getResult());
    }
    @Test @DisplayName("Estado de salud informa disponibilidad y fallos de base") void health() {
        var service=mock(AlertUseCase.class); var health=new HealthRest(service);
        assertEquals("UP",health.health().block().get("status"));
        when(service.countAlertsByStatus(eq("PENDIENTE"),isNull(),eq(List.of("SUPER_ADMIN")))).thenReturn(Mono.just(3L)).thenReturn(Mono.error(new RuntimeException("offline")));
        assertEquals(3L,health.databaseHealth().block().get("pendingAlerts")); assertEquals("DOWN",health.databaseHealth().block().get("status"));
    }
}
