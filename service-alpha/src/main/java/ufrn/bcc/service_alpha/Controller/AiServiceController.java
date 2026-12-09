package ufrn.bcc.service_alpha.Controller;

import java.util.List;

import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import ufrn.bcc.service_alpha.Client.AiServiceClient;
import ufrn.bcc.service_alpha.Client.AiServiceClient.PerguntaRequest;
import ufrn.bcc.service_alpha.Client.LambdaServiceClient;

@RestController
@RequestMapping("/aiservice")
public class AiServiceController {

    private final AiServiceClient cliente;
    private final LambdaServiceClient lambdaServiceClient;
    private final ObjectMapper json;
    private final RateLimiter limitePerguntas;

    public AiServiceController(AiServiceClient cliente, LambdaServiceClient lambdaServiceClient, ObjectMapper json,
                               RateLimiterRegistry rateLimiterRegistry) {
        this.cliente = cliente;
        this.lambdaServiceClient = lambdaServiceClient;
        this.json = json;

        this.limitePerguntas = rateLimiterRegistry.rateLimiter("aiservice-perguntas");
    }

    @PostMapping(path = "/perguntas", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> responder(@RequestBody PerguntaRequest pergunta) {
        if (!limitePerguntas.acquirePermission()) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Limite de perguntas atingido. Tente novamente em instantes.");
        }
        return encaminhar(cliente.responder(pergunta), true);
    }
    @PostMapping(path = "/documentos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> indexar(@RequestPart("arquivo") MultipartFile arquivo) {
        var headers = new HttpHeaders();
        if (arquivo.getContentType() != null) {
            headers.set(HttpHeaders.CONTENT_TYPE, arquivo.getContentType());
        }
        return encaminhar(cliente.indexar(new HttpEntity<>(arquivo.getResource(), headers)), false);
    }

    @PostMapping(path = "/cpf", consumes = MediaType.APPLICATION_JSON_VALUE)
    public String responder1(@RequestBody String cpf) {
        return lambdaServiceClient.mascararCpf(cpf);
    }

    private ResponseEntity<byte[]> encaminhar(ResponseEntity<byte[]> resposta, boolean mascararResposta) {
        var origem = resposta.getHeaders();
        var headers = new HttpHeaders();
        for (String nome : List.of(HttpHeaders.CONTENT_TYPE, HttpHeaders.LOCATION, HttpHeaders.RETRY_AFTER)) {
            if (origem.containsHeader(nome)) {
                headers.addAll(nome, origem.getOrEmpty(nome));
            }
        }
        byte[] corpo = resposta.getBody();
        if (mascararResposta && resposta.getStatusCode().is2xxSuccessful() && corpo != null && corpo.length > 0) {
            var objeto = (ObjectNode) json.readTree(corpo);
            String mensagem = objeto.required("resposta").asString();
            objeto.put("resposta", lambdaServiceClient.mascararCpf(mensagem));
            corpo = json.writeValueAsBytes(objeto);
        }
        return ResponseEntity.status(resposta.getStatusCode()).headers(headers).body(corpo);
    }
}
