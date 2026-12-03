package pe.edu.vallegrande.vgmsalerts;

import org.junit.jupiter.api.*;
import org.openqa.selenium.*;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.remote.RemoteWebDriver;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class AlertsBrowserIT {
    private WebDriver browser;
    private final String base = System.getProperty("alerts.baseUrl", "http://host.docker.internal:19006");
    @BeforeEach void openBrowser() throws Exception {
        ChromeOptions options = new ChromeOptions(); options.addArguments("--headless=new", "--no-sandbox");
        browser = new RemoteWebDriver(URI.create(System.getProperty("selenium.remoteUrl", "http://localhost:4444")).toURL(), options);
        browser.manage().timeouts().scriptTimeout(Duration.ofSeconds(15));
    }
    @AfterEach void closeBrowser() { if (browser != null) browser.quit(); }
    @Test @DisplayName("El navegador comprueba el estado público del microservicio")
    void healthIsAvailable() {
        browser.get(base + "/api/health");
        assertTrue(browser.findElement(By.tagName("body")).getText().contains("vg-ms-alertas"));
        assertTrue(browser.findElement(By.tagName("body")).getText().contains("UP"));
    }
    @Test @DisplayName("El navegador sin sesión no puede consultar alertas protegidas")
    void anonymousCannotReadAlerts() {
        browser.get(base + "/api/health");
        Object status = ((JavascriptExecutor) browser).executeAsyncScript(
            "const done=arguments[arguments.length-1]; fetch('/api/alerts').then(r=>done(r.status)).catch(()=>done(0));");
        assertEquals(401L, ((Number) status).longValue());
    }
}
