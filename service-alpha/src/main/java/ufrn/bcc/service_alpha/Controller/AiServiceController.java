package ufrn.bcc.service_alpha.Controller;

import java.util.List;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import ufrn.bcc.service_alpha.Client.AiServiceClient;
import ufrn.bcc.service_alpha.Client.AiServiceClient.PerguntaRequest;

@RestController
@RequestMapping("/aiservice")
public class AiServiceController {

    private final AiServiceClient cliente;

    public AiServiceController(AiServiceClient cliente) {
        this.cliente = cliente;
    }

    @PostMapping(path = "/perguntas", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> responder(@RequestBody PerguntaRequest pergunta) {
        return encaminhar(cliente.responder(pergunta));
    }

    @PostMapping(path = "/documentos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> indexar(@RequestPart("arquivo") MultipartFile arquivo) {
        var headers = new HttpHeaders();
        if (arquivo.getContentType() != null) {
            headers.set(HttpHeaders.CONTENT_TYPE, arquivo.getContentType());
        }
        return encaminhar(cliente.indexar(new HttpEntity<>(arquivo.getResource(), headers)));
    }

    private static ResponseEntity<byte[]> encaminhar(ResponseEntity<byte[]> resposta) {
        var origem = resposta.getHeaders();
        var headers = new HttpHeaders();
        for (String nome : List.of(HttpHeaders.CONTENT_TYPE, HttpHeaders.LOCATION, HttpHeaders.RETRY_AFTER)) {
            if (origem.containsHeader(nome)) {
                headers.addAll(nome, origem.getOrEmpty(nome));
            }
        }
        return ResponseEntity.status(resposta.getStatusCode()).headers(headers).body(resposta.getBody());
    }
}
