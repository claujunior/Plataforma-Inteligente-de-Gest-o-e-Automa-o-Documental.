package ufrn.bcc.aiservice.service;

import java.time.Duration;
import java.util.function.Function;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class ClienteMcp {

    private final LoadBalancerClient loadBalancer;
    private final boolean habilitado;
    private final String servico;
    private final String endpoint;

    public ClienteMcp(LoadBalancerClient loadBalancer,
                      @Value("${app.mcp.enabled}") boolean habilitado,
                      @Value("${app.mcp.service-id}") String servico,
                      @Value("${app.mcp.endpoint}") String endpoint) {
        this.loadBalancer = loadBalancer;
        this.habilitado = habilitado;
        this.servico = servico;
        this.endpoint = endpoint;
    }

    public String comFerramentas(Function<ToolCallback[], String> usarFerramentas) {
        if (!habilitado) {
            return usarFerramentas.apply(new ToolCallback[0]);
        }

        var instancia = loadBalancer.choose(servico);
        if (instancia == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Servidor MCP indisponível no Eureka.");
        }

        var transporte = HttpClientStreamableHttpTransport.builder(instancia.getUri().toString())
                .endpoint(endpoint)
                .connectTimeout(Duration.ofSeconds(3))
                .build();
        try (var cliente = McpClient.sync(transporte).requestTimeout(Duration.ofSeconds(15)).build()) {
            return usarFerramentas.apply(descobrirFerramentas(cliente));
        }
    }

    private ToolCallback[] descobrirFerramentas(McpSyncClient cliente) {
        try {
            cliente.initialize();
            return SyncMcpToolCallbackProvider.builder().mcpClients(cliente).build().getToolCallbacks();
        } catch (RuntimeException falha) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Falha ao carregar as ferramentas do servidor MCP.", falha);
        }
    }
}
