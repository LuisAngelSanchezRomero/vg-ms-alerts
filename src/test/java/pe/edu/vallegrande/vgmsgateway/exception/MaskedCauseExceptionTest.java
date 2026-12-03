package pe.edu.vallegrande.vgmsgateway.exception;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MaskedCauseExceptionTest {

    @Test
    @DisplayName("STD-074: keeps types, chain and stack; SEC-018: masks personal data and secrets")
    void keepsChainAndStackButMasksPersonalData() {
        RuntimeException root = new RuntimeException("E11000 dup key: { dni: \"12345678\" } mail ana.p@mail.com "
                + "uri mongodb://admin:pw@db:27017/db_users?authSource=admin phone 987654321 auth Bearer abc.def.ghi");
        IllegalStateException ex = new IllegalStateException("call failed", root);

        Throwable logged = MaskedCauseException.of(ex);

        assertEquals("java.lang.IllegalStateException: call failed", logged.getMessage());
        assertArrayEquals(ex.getStackTrace(), logged.getStackTrace());
        Throwable cause = logged.getCause();
        assertArrayEquals(root.getStackTrace(), cause.getStackTrace());
        assertNull(cause.getCause());
        String text = cause.getMessage();
        assertTrue(text.startsWith("java.lang.RuntimeException: E11000 dup key"), text);
        assertTrue(text.contains("db:27017/db_users"), text);
        for (String secret : new String[] {"12345678", "ana.p@mail.com", "admin:pw", "authSource", "987654321", "abc.def.ghi"}) {
            assertFalse(text.contains(secret), secret + " in " + text);
        }
    }

    @Test
    void nullAndCyclesAreSafe() {
        assertNull(MaskedCauseException.of(null));
        RuntimeException a = new RuntimeException("a");
        RuntimeException b = new RuntimeException("b", a);
        a.initCause(b);
        Throwable logged = MaskedCauseException.of(a);
        assertEquals("java.lang.RuntimeException: b", logged.getCause().getMessage());
        assertNull(logged.getCause().getCause());
    }

    @Test
    void veryLongEmailIsMaskedWithoutOverflow() {
        String longEmail = "ana@mail" + ".com".repeat(20_000);

        assertEquals("mail ***@***", MaskedCauseException.mask("mail " + longEmail));
    }

    @Test
    @DisplayName("A Reactor checkpoint moves the stack to a suppressed exception: the stack is kept, the URL is not")
    void keepsTheStackMovedByACheckpoint() {
        IllegalStateException ex = new IllegalStateException("x");
        StackTraceElement[] stack = ex.getStackTrace();
        assertTrue(stack.length > 1);
        Mono.error(ex).checkpoint("HTTP GET \"/api/x?access_token=abc\"").onErrorComplete().block();
        assertEquals(1, ex.getStackTrace().length);

        Throwable logged = MaskedCauseException.of(ex);

        assertArrayEquals(stack, logged.getStackTrace());
        assertEquals(0, logged.getSuppressed().length);
    }
}
