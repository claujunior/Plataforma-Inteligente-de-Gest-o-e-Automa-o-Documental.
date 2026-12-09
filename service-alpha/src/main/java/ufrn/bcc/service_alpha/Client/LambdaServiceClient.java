package ufrn.bcc.service_alpha.Client;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

@HttpExchange
public interface LambdaServiceClient {

    @PostExchange(contentType = MediaType.TEXT_PLAIN_VALUE + ";charset=UTF-8")
    String mascararCpf(@RequestBody String texto);
}
