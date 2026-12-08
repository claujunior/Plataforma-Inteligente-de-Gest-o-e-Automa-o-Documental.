package ufrn.bcc.service_alpha.Client;

import org.springframework.core.io.Resource;
import org.springframework.http.HttpEntity;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

@HttpExchange(accept = MediaType.APPLICATION_JSON_VALUE)
public interface AiServiceClient {

    @PostExchange(url = "/perguntas", contentType = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<byte[]> responder(@RequestBody PerguntaRequest pergunta);

    @PostExchange(url = "/documentos", contentType = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<byte[]> indexar(@RequestPart("arquivo") HttpEntity<Resource> arquivo);

    record PerguntaRequest(String pergunta, String usuario, String conversaId) {}
}
