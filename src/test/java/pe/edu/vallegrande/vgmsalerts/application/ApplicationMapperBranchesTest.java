package pe.edu.vallegrande.vgmsalerts.application;
import org.junit.jupiter.api.*;
import pe.edu.vallegrande.vgmsalerts.application.mapper.AlertApplicationMapper;
import pe.edu.vallegrande.vgmsalerts.application.dto.request.FilterAlertsRequest;
import pe.edu.vallegrande.vgmsalerts.domain.model.Alert;
import pe.edu.vallegrande.vgmsalerts.domain.model.AuditLog;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class ApplicationMapperBranchesTest {
    AlertApplicationMapper mapper = new AlertApplicationMapper();
    @Test @DisplayName("Filtros normalizan roles, límites y ámbito") void filters() {
        var a=mapper.toFilterRequest(" user "," bomberos "," org ",Arrays.asList(" super_admin ","USER","user",null," "),0,25);
        assertEquals("user",a.userId()); assertEquals("org",a.organizationId()); assertEquals(List.of("SUPER_ADMIN","USER"),a.roles()); assertEquals(25,a.limit()); assertFalse(a.globalScope()); assertTrue(a.hasAnyScope());
        var b=mapper.toFilterRequest(null,null,null,List.of("ROLE_SUPER_ADMIN"),201,0); assertEquals(50,b.limit()); assertTrue(b.globalScope()); assertTrue(b.hasAnyScope());
        var c=mapper.toFilterRequest(" "," "," ",null,200,201); assertEquals(200,c.limit()); assertFalse(c.hasAnyScope());
        assertTrue(new FilterAlertsRequest("user",null,null,List.of(),1,false).hasAnyScope());
        assertTrue(new FilterAlertsRequest(null,null,"org",List.of(),1,false).hasAnyScope());
        assertFalse(new FilterAlertsRequest(" ",null," ",List.of(),1,false).hasAnyScope());
    }
    @Test @DisplayName("Auditoría normaliza campos opcionales y valores predeterminados") void audit() {
        var defaultLog=mapper.toAuditLog(null," ",null,null,null,null); assertEquals("anonymous",defaultLog.getActorId()); assertNull(defaultLog.getOrganizationId()); assertEquals("ALERT_MUTATION",defaultLog.getAction()); assertEquals("SUCCESS",defaultLog.getResult());
        var actual=mapper.toAuditLog(" user "," org "," CREATE "," id "," failed ","detail"); assertEquals("user",actual.getActorId()); assertEquals("FAILED",actual.getResult()); assertEquals("id",actual.getResourceId());
        assertNull(mapper.toAuditSummary((AuditLog)null)); assertEquals("FAILED",mapper.toAuditSummary(actual).result());
        assertEquals("UNKNOWN",mapper.toAuditSummary(null,null,null,null,null).status());
        var alert=Alert.builder().build(); alert.setReporterUserId("owner"); assertEquals("owner",mapper.toAuditSummary(alert,null,null).actorId());
        alert.setStatus("PENDIENTE"); assertEquals("ok",mapper.toAuditSummary(alert,"CREATE","actor","ok",null).result());
    }
}
