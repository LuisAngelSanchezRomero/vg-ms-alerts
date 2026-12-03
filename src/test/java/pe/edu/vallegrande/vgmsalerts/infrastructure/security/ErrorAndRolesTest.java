package pe.edu.vallegrande.vgmsalerts.infrastructure.security;
import org.junit.jupiter.api.*;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import pe.edu.vallegrande.vgmsalerts.infrastructure.security.SecurityConfig;
import pe.edu.vallegrande.vgmsalerts.infrastructure.exception.GlobalExceptionHandler;
import pe.edu.vallegrande.vgmsalerts.domain.exception.*;
import pe.edu.vallegrande.vgmsalerts.infrastructure.exception.custom.ClientCommunicationException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class ErrorAndRolesTest {
    @Test @DisplayName("Los roles de diferentes fuentes se normalizan sin duplicados") void roles() {
        assertTrue(SecurityConfig.extractRolesFromJwt(null).isEmpty());
        Jwt jwt=Jwt.withTokenValue("t").header("alg","none").claim("roles",List.of("USER","ROLE_ADMIN"))
          .claim("realm_access",Map.of("roles",List.of("ADMIN","STAFF")))
          .claim("resource_access",Map.of("client",Map.of("roles",List.of("USER","SVC")))).build();
        var roles=SecurityConfig.extractRolesFromJwt(jwt);
        assertEquals(Set.of("USER","ADMIN","STAFF","SVC"),new HashSet<>(roles));
        assertEquals(4,new SecurityConfig().extractAuthorities(jwt).size());
    }
    @Test @DisplayName("El manejador conserva códigos HTTP y mensajes seguros") void errors() {
        var handler=new GlobalExceptionHandler(); var exchange=MockServerWebExchange.from(MockServerHttpRequest.get("/test"));
        assertEquals(401,handler.handleAuthenticationException(new AuthenticationException("secret"),exchange).block().getStatusCode().value());
        assertEquals(404,handler.handleDomainAndClientExceptions(new ResourceNotFoundException("secret"),exchange).block().getStatusCode().value());
        assertEquals(403,handler.handleDomainAndClientExceptions(new UnauthorizedException("secret"),exchange).block().getStatusCode().value());
        assertEquals(409,handler.handleDomainAndClientExceptions(new ConflictException("secret"),exchange).block().getStatusCode().value());
        assertEquals(502,handler.handleDomainAndClientExceptions(new ClientCommunicationException("secret"),exchange).block().getStatusCode().value());
        assertEquals(422,handler.handleValidationAndBadRequest(new ValidationException("secret"),null).block().getStatusCode().value());
        assertEquals(400,handler.handleValidationAndBadRequest(new IllegalArgumentException("secret"),exchange).block().getStatusCode().value());
        var response=handler.handleGeneralException(new RuntimeException("secret"),exchange).block();
        assertEquals(500,response.getStatusCode().value()); assertFalse(response.getBody().toString().contains("secret"));
    }
}
