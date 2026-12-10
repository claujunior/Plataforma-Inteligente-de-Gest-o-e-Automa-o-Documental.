package ufrn.bcc.aiservice.config;

import java.time.Duration;
import java.util.List;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import org.springframework.ai.mcp.client.common.autoconfigure.NamedClientMcpTransport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "spring.ai.mcp.client.enabled", havingValue = "true")
public class McpTransportConfig {

    @Bean
    List<NamedClientMcpTransport> transportesMcp(@Value("${app.mcp.base-url}") String baseUrl,
                                               @Value("${app.mcp.endpoint}") String endpoint) {
        var transporte = HttpClientStreamableHttpTransport.builder(baseUrl)
                .endpoint(endpoint)
                .connectTimeout(Duration.ofSeconds(3))
                .build();
        return List.of(new NamedClientMcpTransport("funcionarios", transporte));
    }
}
