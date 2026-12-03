package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident;
import org.junit.jupiter.api.*;
import org.springframework.http.*;
import org.springframework.web.reactive.function.client.*;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.exception.UnauthorizedException;
import pe.edu.vallegrande.vgmsalerts.infrastructure.exception.custom.ClientCommunicationException;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident.IncidentClientAdapter;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident.mapper.IncidentClientMapper;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
class IncidentHttpTest {
    AtomicReference<ClientRequest> captured; Alert alert;
    @BeforeEach void setup() { captured=new AtomicReference<>(); alert=Alert.builder().build(); alert.setId("a1"); alert.setOrganizationId("org"); }
    IncidentClientAdapter client(HttpStatus status, String body) {
        ExchangeFunction exchange=request -> { captured.set(request); return Mono.just(ClientResponse.create(status).header("Content-Type","application/json").body(body).build()); };
        return new IncidentClientAdapter(WebClient.builder().baseUrl("http://incident.test").exchangeFunction(exchange).build(),new IncidentClientMapper());
    }
    @Test @DisplayName("Creación transmite token y obtiene incidente vinculado") void create() {
        var adapter=client(HttpStatus.OK,"{\"id\":\"i1\",\"municipalityId\":\"org\",\"ubigeo\":\"150501\"}");
        StepVerifier.create(adapter.processNewAlert(alert,"Bearer abc")).assertNext(i -> assertEquals("i1",i.id())).verifyComplete();
        assertEquals("Bearer abc",captured.get().headers().getFirst("Authorization")); assertEquals("/api/incidents/process-alert",captured.get().url().getPath());
    }
    @Test @DisplayName("Consulta y evidencia usan rutas seguras") void findAndEvidence() {
        var adapter=client(HttpStatus.OK,"[{\"id\":\"i1\"}]");
        StepVerifier.create(adapter.findIncidentsByAlertId("a1","abc")).expectNext("i1").verifyComplete();
        assertEquals("/api/incidents/alert/a1",captured.get().url().getPath());
        StepVerifier.create(adapter.registerLateEvidence("a1",List.of(),"abc")).verifyComplete();
        assertEquals("/api/incidents/alert/a1/evidence",captured.get().url().getPath());
        assertThrows(IllegalArgumentException.class,() -> adapter.findIncidentsByAlertId("../admin","abc"));
        assertThrows(IllegalArgumentException.class,() -> adapter.registerLateEvidence("../admin",List.of(),"abc"));
    }
    @Test @DisplayName("Errores de autorización del servicio externo no se convierten en éxito") void unauthorized() {
        var adapter=client(HttpStatus.FORBIDDEN,"{}");
        StepVerifier.create(adapter.processNewAlert(alert,"abc")).expectError(UnauthorizedException.class).verify();
        StepVerifier.create(adapter.findIncidentsByAlertId("a1","abc")).expectError(UnauthorizedException.class).verify();
        StepVerifier.create(adapter.registerLateEvidence("a1",List.of(),"abc")).expectError(UnauthorizedException.class).verify();
    }
    @Test @DisplayName("Fallas del servicio externo se propagan como errores controlados") void serverFailure() {
        var adapter=client(HttpStatus.INTERNAL_SERVER_ERROR,"{}");
        StepVerifier.create(adapter.processNewAlert(alert,"abc")).expectError(ClientCommunicationException.class).verify();
        StepVerifier.create(adapter.findIncidentsByAlertId("a1","abc")).expectError(ClientCommunicationException.class).verify();
        StepVerifier.create(adapter.registerLateEvidence("a1",List.of(),"abc")).expectError(ClientCommunicationException.class).verify();
    }
}
