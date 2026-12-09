package ufrn.bcc.service_alpha.Controller;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.ResourceAccessException;
import tools.jackson.databind.json.JsonMapper;
import ufrn.bcc.service_alpha.Client.AiServiceClient;
import ufrn.bcc.service_alpha.Client.AiServiceClient.PerguntaRequest;
import ufrn.bcc.service_alpha.Client.LambdaServiceClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AiServiceControllerTest {
    private final AiServiceClient cliente = mock(AiServiceClient.class);
    private final LambdaServiceClient lambda = mock(LambdaServiceClient.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private final RateLimiterRegistry rateLimiterRegistry = RateLimiterRegistry.of(RateLimiterConfig.custom()
            .limitForPeriod(5)
            .limitRefreshPeriod(Duration.ofMinutes(1))
            .timeoutDuration(Duration.ZERO)
            .build());
    private final AiServiceController controller = new AiServiceController(cliente, lambda, json, rateLimiterRegistry);
    private final PerguntaRequest pergunta = new PerguntaRequest("Qual é o CPF?", null, null);

    @Test
    void mascaraApenasOTextoDaResposta() {
        var corpo = """
                {"resposta":"O CPF é 999.999.101-73.","conversaId":"99999910173","outroCampo":7}
                """.getBytes(StandardCharsets.UTF_8);
        when(cliente.responder(pergunta)).thenReturn(ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(corpo));
        when(lambda.mascararCpf("O CPF é 999.999.101-73.")).thenReturn("O CPF é ***.***.***-**.");

        var retorno = controller.responder(pergunta);
        var resposta = json.readTree(retorno.getBody());

        assertEquals(HttpStatus.OK, retorno.getStatusCode());
        assertEquals(MediaType.APPLICATION_JSON, retorno.getHeaders().getContentType());
        assertEquals("O CPF é ***.***.***-**.", resposta.get("resposta").asString());
        assertEquals("99999910173", resposta.get("conversaId").asString());
        assertEquals(7, resposta.get("outroCampo").asInt());
        verify(lambda).mascararCpf("O CPF é 999.999.101-73.");
    }

    @Test
    void encaminhaErroDaIaEUploadSemChamarALambda() {
        byte[] erro = "{\"detail\":\"Pergunta inválida\"}".getBytes(StandardCharsets.UTF_8);
        byte[] documento = "{\"arquivo\":\"manual.txt\",\"chunks\":1}".getBytes(StandardCharsets.UTF_8);
        when(cliente.responder(pergunta)).thenReturn(ResponseEntity.badRequest().body(erro));
        when(cliente.indexar(any())).thenReturn(ResponseEntity.status(HttpStatus.CREATED).body(documento));

        var retornoPergunta = controller.responder(pergunta);
        var arquivo = new MockMultipartFile("arquivo", "manual.txt", MediaType.TEXT_PLAIN_VALUE, new byte[] {1});
        var retornoDocumento = controller.indexar(arquivo);

        assertEquals(HttpStatus.BAD_REQUEST, retornoPergunta.getStatusCode());
        assertSame(erro, retornoPergunta.getBody());
        assertEquals(HttpStatus.CREATED, retornoDocumento.getStatusCode());
        assertSame(documento, retornoDocumento.getBody());
        verifyNoInteractions(lambda);
    }

    @Test
    void retorna429ApenasParaPerguntasSemPermissao() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        when(cliente.responder(pergunta)).thenReturn(ResponseEntity.ok().build());
        when(cliente.indexar(any())).thenReturn(ResponseEntity.status(HttpStatus.CREATED).build());

        for (int chamada = 0; chamada < 5; chamada++) {
            mvc.perform(post("/aiservice/perguntas").contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsBytes(pergunta)))
                    .andExpect(status().isOk());
        }
        mvc.perform(post("/aiservice/perguntas").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(pergunta)))
                .andExpect(status().isTooManyRequests());
        mvc.perform(multipart("/aiservice/documentos").file(
                        new MockMultipartFile("arquivo", "manual.txt", MediaType.TEXT_PLAIN_VALUE, new byte[] {1})))
                .andExpect(status().isCreated());

        verify(cliente, times(5)).responder(pergunta);
        verify(cliente).indexar(any());
        verifyNoInteractions(lambda);
    }

    @Test
    void propagaErroDaLambda() {
        byte[] corpo = "{\"resposta\":\"999.999.101-73\",\"conversaId\":\"abc\"}".getBytes(StandardCharsets.UTF_8);
        when(cliente.responder(pergunta)).thenReturn(ResponseEntity.ok(corpo));
        var falha = new ResourceAccessException("Lambda indisponível");
        when(lambda.mascararCpf("999.999.101-73")).thenThrow(falha);

        var erro = assertThrows(ResourceAccessException.class, () -> controller.responder(pergunta));

        assertSame(falha, erro);
    }
}
