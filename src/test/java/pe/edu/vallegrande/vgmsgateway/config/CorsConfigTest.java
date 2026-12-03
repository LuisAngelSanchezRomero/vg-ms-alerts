package pe.edu.vallegrande.vgmsgateway.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorsConfigTest {

    @Test
    void originWithPath_isTrimmedToOrigin() {
        assertEquals("https://app.example.com", CorsConfig.toOriginPattern("https://app.example.com/mobile-app/"));
        assertEquals("http://localhost:*", CorsConfig.toOriginPattern("http://localhost:4200"));
    }

    @Test
    void envOrigins_areAddedToDefaults() {
        assertTrue(CorsConfig.resolveOriginPatterns("https://app.example.com").contains("https://app.example.com"));
        assertTrue(CorsConfig.resolveOriginPatterns("").contains("http://localhost:*"));
    }
}
