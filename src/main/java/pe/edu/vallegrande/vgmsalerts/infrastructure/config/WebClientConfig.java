package pe.edu.vallegrande.vgmsalerts.infrastructure.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import reactor.netty.http.client.HttpClient;
import io.netty.channel.ChannelOption;
import java.time.Duration;

@Configuration
public class WebClientConfig {
    private static final int CONNECT_TIMEOUT_MILLIS = 3000;
    private static final Duration RESPONSE_TIMEOUT = Duration.ofSeconds(10);

    @Bean
    public WebClient.Builder webClientBuilder() {
        return WebClient.builder();
    }

    @Bean
    public WebClient incidentWebClient(
            WebClient.Builder builder,
            @Value("${services.incidentes.url:${services.incidents.url:http://localhost:9003}}") String incidentsUrl) {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, CONNECT_TIMEOUT_MILLIS)
                .responseTimeout(RESPONSE_TIMEOUT);
        return builder.clientConnector(new ReactorClientHttpConnector(httpClient)).baseUrl(incidentsUrl).build();
    }
}

