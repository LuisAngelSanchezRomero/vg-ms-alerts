package pe.edu.vallegrande.vgmsgateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.OrderedGatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * For routes to third parties: rebuilds the request headers from an allowlist, so the token, the cookies and the
 * X-User-* / X-Municipality-Id headers never leave the platform (SEC-018).
 */
@Component
public class ExternalServiceGatewayFilterFactory
        extends AbstractGatewayFilterFactory<ExternalServiceGatewayFilterFactory.Config> {

    // Content-* describe an uploaded body (the logo); they carry nothing about the user.
    private static final List<String> ALLOWED = List.of(
            HttpHeaders.ACCEPT, HttpHeaders.ACCEPT_LANGUAGE, HttpHeaders.CONTENT_TYPE, HttpHeaders.CONTENT_LENGTH);

    public ExternalServiceGatewayFilterFactory() {
        super(Config.class);
    }

    @Override
    public List<String> shortcutFieldOrder() {
        return List.of("userAgent");
    }

    @Override
    public GatewayFilter apply(Config config) {
        // After IdentityHeadersGatewayFilter (LOWEST_PRECEDENCE - 10), which adds the identity headers.
        return new OrderedGatewayFilter((exchange, chain) -> chain.filter(exchange.mutate()
                .request(request -> request.headers(headers -> {
                    HttpHeaders allowed = new HttpHeaders();
                    ALLOWED.forEach(name -> headers.getOrEmpty(name).forEach(value -> allowed.add(name, value)));
                    headers.clear();
                    headers.addAll(allowed);
                    headers.set(HttpHeaders.USER_AGENT, config.getUserAgent());
                }))
                .build()), Ordered.LOWEST_PRECEDENCE - 5);
    }

    public static class Config {
        private String userAgent;

        public String getUserAgent() {
            return userAgent;
        }

        public void setUserAgent(String userAgent) {
            this.userAgent = userAgent;
        }
    }
}
