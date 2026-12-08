package ufrn.bcc.service_alpha.Configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;
import ufrn.bcc.service_alpha.Client.AiServiceClient;
import ufrn.bcc.service_alpha.Client.LambdaServiceClient;

@Configuration
public class LambdaServiceClientConfig {
    @Value("${iplambda}")
    private String iplambda;

    @Bean
    LambdaServiceClient lambdaServiceClient(RestClient.Builder builder) {

        var restClient = builder.baseUrl(iplambda)
                .requestFactory(new JdkClientHttpRequestFactory())
                .defaultStatusHandler(HttpStatusCode::isError, (requisicao, resposta) -> {
                })
                .build();

        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(restClient))
                .build()
                .createClient(LambdaServiceClient.class);
    }
}
