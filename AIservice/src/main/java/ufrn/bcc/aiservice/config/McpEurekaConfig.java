package ufrn.bcc.aiservice.config;

import java.time.Duration;
import java.util.List;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import org.springframework.ai.mcp.client.common.autoconfigure.NamedClientMcpTransport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "spring.ai.mcp.client.enabled", havingValue = "true")
public class McpEurekaConfig {

    @Bean
    List<NamedClientMcpTransport> transportesMcp(LoadBalancerClient loadBalancer,
                                               @Value("${app.mcp.service-id}") String servico,
                                               @Value("${app.mcp.endpoint}") String endpoint)
            throws InterruptedException {
        var instancia = aguardarInstancia(loadBalancer, servico);
        var transporte = HttpClientStreamableHttpTransport.builder(instancia.getUri().toString())
                .endpoint(endpoint)
                .connectTimeout(Duration.ofSeconds(3))
                .build();
        return List.of(new NamedClientMcpTransport("funcionarios", transporte));
    }

    private ServiceInstance aguardarInstancia(LoadBalancerClient loadBalancer, String servico)
            throws InterruptedException {
        // O servidor MCP pode ficar pronto antes de a instância aparecer no registro local do Eureka.
        long prazo = System.nanoTime() + Duration.ofSeconds(45).toNanos();
        do {
            var instancia = loadBalancer.choose(servico);
            if (instancia != null) {
                return instancia;
            }
            Thread.sleep(Duration.ofSeconds(1));
        } while (System.nanoTime() < prazo);
        throw new IllegalStateException("Nenhuma instância de " + servico + " encontrada no Eureka.");
    }
}
