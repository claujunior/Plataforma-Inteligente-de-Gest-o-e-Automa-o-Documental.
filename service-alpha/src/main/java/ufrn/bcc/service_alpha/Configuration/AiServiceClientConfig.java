package ufrn.bcc.service_alpha.Configuration;

import org.springframework.cloud.client.loadbalancer.DeferringLoadBalancerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;
import ufrn.bcc.service_alpha.Client.AiServiceClient;

@Configuration
public class AiServiceClientConfig {

    @Bean
    AiServiceClient aiServiceClient(RestClient.Builder builder) {

        var restClient = builder.baseUrl("http://aiservice")
                .requestFactory(new JdkClientHttpRequestFactory())
                .defaultStatusHandler(HttpStatusCode::isError, (requisicao, resposta) -> {
                })
                .build();

        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(restClient))
                .build()
                .createClient(AiServiceClient.class);
    }
}
