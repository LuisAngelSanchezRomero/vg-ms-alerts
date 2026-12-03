package pe.edu.vallegrande.vgmsalerts.infrastructure.config;
import org.junit.jupiter.api.*;
import org.springframework.security.oauth2.jwt.Jwt;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.port.in.AlertUseCase;
import pe.edu.vallegrande.vgmsalerts.infrastructure.config.*;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.controller.AdminAlertRest;
import pe.edu.vallegrande.vgmsalerts.infrastructure.adapter.in.rest.mapper.AlertDtoMapper;
import reactor.core.publisher.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class ConfigurationAndAdminTest {
    @Test @DisplayName("OpenAPI declara la autenticación Bearer") void openApi() {
        var api=new OpenApiConfig().customOpenAPI(); assertTrue(api.getInfo().getTitle().contains("Alertas"));
        assertEquals("bearer",api.getComponents().getSecuritySchemes().get("bearerAuth").getScheme());
        assertTrue(api.getSecurity().get(0).containsKey("bearerAuth"));
        var web=new WebClientConfig(); assertNotNull(web.incidentWebClient(web.webClientBuilder(),"http://localhost:9003"));
    }
    @Test @DisplayName("Los endpoints administrativos conservan la organización del JWT") void admin() {
        var usecase=mock(AlertUseCase.class); var controller=new AdminAlertRest(usecase,new AlertDtoMapper());
        Jwt jwt=Jwt.withTokenValue("token").header("alg","none").claim("uid","u1").claim("organization_id","org1").claim("tipoEntidad","MUNI").claim("roles",List.of("SUPER_ADMIN")).build();
        var alert=Alert.builder().build(); alert.setId("a1");
        when(usecase.getAlerts("u1","MUNI","org1",List.of("SUPER_ADMIN"),"token")).thenReturn(Flux.just(alert));
        when(usecase.countAlertsByStatus("PENDIENTE",null,"org1",List.of("SUPER_ADMIN"))).thenReturn(Mono.just(1L));
        when(usecase.deleteAlert("a1","u1","org1",List.of("SUPER_ADMIN"))).thenReturn(Mono.empty());
        assertEquals("a1",controller.listAllAlerts(jwt,null).blockFirst().getId());
        assertEquals(1L,controller.countAlerts("PENDIENTE",jwt,null).block().getBody());
        assertEquals(204,controller.deleteAlert("a1",jwt).block().getStatusCode().value());
        verify(usecase).deleteAlert("a1","u1","org1",List.of("SUPER_ADMIN"));
    }
    @Test @DisplayName("Una petición sin JWT no provoca un error de puntero nulo") void adminWithoutJwt() {
        var usecase=mock(AlertUseCase.class); var controller=new AdminAlertRest(usecase,new AlertDtoMapper());
        when(usecase.getAlerts(null,null,null,List.of(),null)).thenReturn(Flux.empty());
        assertTrue(controller.listAllAlerts(null,null).collectList().block().isEmpty());
        verify(usecase).getAlerts(null,null,null,List.of(),null);
    }
}
