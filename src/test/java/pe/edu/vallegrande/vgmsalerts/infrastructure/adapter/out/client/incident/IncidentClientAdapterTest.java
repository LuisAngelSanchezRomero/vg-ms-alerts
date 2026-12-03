package pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.reactive.function.client.WebClient;
import pe.edu.vallegrande.vgmsalerts.domain.exception.UnauthorizedException;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.model.Location;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.out.client.incident.mapper.IncidentClientMapper;
import reactor.test.StepVerifier;

import java.util.List;

import static org.mockito.Mockito.mock;

@ExtendWith(MockitoExtension.class)
class IncidentClientAdapterTest {

    @Mock
    private WebClient webClient;

    private IncidentClientMapper mapper;
    private IncidentClientAdapter adapter;
    private Alert testAlert;

    @BeforeEach
    void setUp() {
        mapper = new IncidentClientMapper();
        adapter = new IncidentClientAdapter(webClient, mapper);

        testAlert = Alert.builder().build();
        testAlert.setId("6a4e691b6b73927dbd10a002");
        testAlert.setReporterUserId("user-1");
        testAlert.setEmergencyType("INCENDIO");
        testAlert.setLocation(new Location(-12.0464, -77.0428));
    }

    @Test
    @DisplayName("SEC-011: processNewAlert without token fails immediately with UnauthorizedException")
    void processNewAlertWithoutTokenFailsFast() {
        StepVerifier.create(adapter.processNewAlert(testAlert, null))
                .expectErrorMatches(e -> e instanceof UnauthorizedException
                        && e.getMessage().contains("Token de autenticación requerido"))
                .verify();

        StepVerifier.create(adapter.processNewAlert(testAlert, "   "))
                .expectErrorMatches(e -> e instanceof UnauthorizedException
                        && e.getMessage().contains("Token de autenticación requerido"))
                .verify();
    }

    @Test
    @DisplayName("SEC-011: findIncidentsByAlertId without token fails immediately with UnauthorizedException")
    void findIncidentsByAlertIdWithoutTokenFailsFast() {
        StepVerifier.create(adapter.findIncidentsByAlertId("6a4e691b6b73927dbd10a002", null))
                .expectErrorMatches(e -> e instanceof UnauthorizedException
                        && e.getMessage().contains("Token de autenticación requerido"))
                .verify();

        StepVerifier.create(adapter.findIncidentsByAlertId("6a4e691b6b73927dbd10a002", ""))
                .expectErrorMatches(e -> e instanceof UnauthorizedException
                        && e.getMessage().contains("Token de autenticación requerido"))
                .verify();
    }

    @Test
    @DisplayName("SEC-011: registerLateEvidence without token fails immediately with UnauthorizedException")
    void registerLateEvidenceWithoutTokenFailsFast() {
        StepVerifier.create(adapter.registerLateEvidence("6a4e691b6b73927dbd10a002", List.of(), null))
                .expectErrorMatches(e -> e instanceof UnauthorizedException
                        && e.getMessage().contains("Token de autenticación requerido"))
                .verify();

        StepVerifier.create(adapter.registerLateEvidence("6a4e691b6b73927dbd10a002", List.of(), "  "))
                .expectErrorMatches(e -> e instanceof UnauthorizedException
                        && e.getMessage().contains("Token de autenticación requerido"))
                .verify();
    }
}
