package ufrn.bcc.aiservice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.greaterThan;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jayway.jsonpath.JsonPath;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import ufrn.bcc.aiservice.config.ChatMemoryConfig;
import ufrn.bcc.aiservice.config.RagConfig;
import ufrn.bcc.aiservice.controller.DocumentoController;
import ufrn.bcc.aiservice.controller.PerguntaController;
import ufrn.bcc.aiservice.service.DocumentoService;
import ufrn.bcc.aiservice.service.PerguntaService;

class RagFluxoTest {

    private final EmbeddingModel embedding = mock(EmbeddingModel.class);
    private final ChatModel chat = mock(ChatModel.class);
    private final VectorStore vectorStore = new RagConfig().vectorStore(embedding);
    private final ChatMemory chatMemory = new ChatMemoryConfig().chatMemory();
    private final DocumentoService documentos = new DocumentoService(vectorStore);
    private PerguntaService perguntas;
    private MockMvc mvc;

    @BeforeEach
    void configurarMvc() {
        perguntas = new PerguntaService(ChatClient.builder(chat), vectorStore, chatMemory, List.of());
        mvc = MockMvcBuilders.standaloneSetup(new DocumentoController(documentos), new PerguntaController(perguntas))
                .build();
    }

    @Test
    void recuperaOChunkRelevanteDoArquivoEnviado() throws Exception {
        String pergunta = "Qual é o código de arquivamento {do Projeto Ipê}?";
        when(embedding.embed(pergunta)).thenReturn(new float[] {1, 0});
        when(embedding.embed(any(Document.class))).thenAnswer(chamada -> {
            Document trecho = chamada.getArgument(0);
            return trecho.getText().contains("IPE-7294") ? new float[] {1, 0} : new float[] {0, 1};
        });
        when(chat.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chat.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(
                new Generation(new AssistantMessage("O código é IPE-7294.")))));

        var arquivo = arquivoTexto("historico.txt", "Este trecho fala sobre o histórico da instituição. ".repeat(200)
                + "O código de arquivamento do Projeto Ipê é IPE-7294.");
        mvc.perform(multipart("/documentos").file(arquivo))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.arquivo").value("historico.txt"))
                .andExpect(jsonPath("$.chunks").value(greaterThan(1)));

        mvc.perform(post("/perguntas").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pergunta\":\"" + pergunta + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resposta").value("O código é IPE-7294."));

        var prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chat).call(prompt.capture());
        assertThat(prompt.getValue().getSystemMessage().getText())
                .contains("Você é um assistente de contabilidade.", "Ao analisar planilhas", "cumprimento de uma regra");
        assertThat(prompt.getValue().getUserMessage().getText()).contains(pergunta, "IPE-7294");
    }

    @Test
    void rejeitaArquivoVazioOuSemTexto() throws Exception {
        mvc.perform(multipart("/documentos").file(arquivoTexto("vazio.txt", "")))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart("/documentos").file(arquivoTexto("espacos.txt", "  \n  ")))
                .andExpect(status().isUnprocessableContent());

        verifyNoInteractions(embedding);
    }

    @Test
    void removeChunksParciaisSeUmEmbeddingFalhar() {
        var erro = new IllegalStateException("Falha na geração do embedding");
        when(embedding.embed(any(Document.class))).thenReturn(new float[] {1, 0}).thenThrow(erro);
        when(embedding.embed("arquivo")).thenReturn(new float[] {1, 0});
        var arquivo = arquivoTexto("longo.txt", "O documento contém uma frase para indexar. ".repeat(200));

        assertThatThrownBy(() -> documentos.indexar(arquivo)).isSameAs(erro);

        assertThat(vectorStore.similaritySearch(SearchRequest.builder().query("arquivo").build())).isEmpty();
    }

    @Test
    void reutilizaIdComHistoricoIsoladoELimitadoADezMensagens() throws Exception {
        when(embedding.embed(anyString())).thenReturn(new float[] {1, 0});
        when(chat.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chat.call(any(Prompt.class))).thenReturn(respostaSimulada("Entendi."));

        String conversaId = enviarPergunta("""
                {"pergunta":"Meu nome é Joana."}
                """);
        for (int rodada = 1; rodada <= 5; rodada++) {
            String idRetornado = enviarPergunta("""
                    {"pergunta":"Pergunta %d","conversaId":"%s"}
                    """.formatted(rodada, conversaId));
            assertThat(idRetornado).isEqualTo(conversaId);
        }
        String novaConversa = enviarPergunta("""
                {"pergunta":"Você sabe meu nome?"}
                """);

        var prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(chat, times(7)).call(prompts.capture());
        assertThat(prompts.getAllValues().get(1).getUserMessages().getFirst().getText()).isEqualTo("Meu nome é Joana.");
        assertThat(prompts.getAllValues().get(1).getContents()).contains("Entendi.");
        assertThat(novaConversa).isNotEqualTo(conversaId);
        assertThat(prompts.getValue().getUserMessages()).hasSize(1);
        assertThat(chatMemory.get(conversaId)).hasSize(10)
                .extracting(Message::getText).doesNotContain("Meu nome é Joana.");
        assertThat(chatMemory.get(novaConversa)).hasSize(2);
    }

    @Test
    void usaOMesmoHistoricoQuandoOUsuarioSeRepete() throws Exception {
        when(embedding.embed(anyString())).thenReturn(new float[] {1, 0});
        when(chat.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chat.call(any(Prompt.class))).thenReturn(respostaSimulada("Entendi."));

        assertThat(enviarPergunta("""
                {"pergunta":"Quero saber sobre matrícula.","usuario":"joana"}
                """)).isEqualTo("conversation-joana");
        assertThat(enviarPergunta("""
                {"pergunta":"Quais são os prazos?","usuario":"joana"}
                """)).isEqualTo("conversation-joana");
        assertThat(enviarPergunta("""
                {"pergunta":"Quais são os prazos?","usuario":"maria"}
                """)).isEqualTo("conversation-maria");

        var prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(chat, times(3)).call(prompts.capture());
        assertThat(prompts.getAllValues().get(1).getUserMessages().getFirst().getText())
                .isEqualTo("Quero saber sobre matrícula.");
        assertThat(prompts.getValue().getUserMessages()).hasSize(1);
    }

    @Test
    void preservaHistoricoQuandoOModeloFalha() {
        when(embedding.embed(anyString())).thenReturn(new float[] {1, 0});
        when(chat.getOptions()).thenReturn(ChatOptions.builder().build());
        var falha = new IllegalStateException("Modelo indisponível");
        when(chat.call(any(Prompt.class))).thenReturn(respostaSimulada("Resposta anterior.")).thenThrow(falha);
        String conversaId = UUID.randomUUID().toString();
        perguntas.responder("Pergunta anterior.", conversaId);

        assertThatThrownBy(() -> perguntas.responder("Pergunta que falhou.", conversaId)).isSameAs(falha);

        assertThat(chatMemory.get(conversaId)).extracting(Message::getText)
                .containsExactly("Pergunta anterior.", "Resposta anterior.");
    }

    @Test
    void disponibilizaFerramentasDoClienteMcpInjetado() {
        var clienteMcp = mock(McpSyncClient.class);
        var ferramenta = McpSchema.Tool.builder()
                .name("listar_funcionarios")
                .description("Lista os funcionários cadastrados.")
                .inputSchema(Map.of("type", "object"))
                .build();
        when(clienteMcp.listTools()).thenReturn(new McpSchema.ListToolsResult(List.of(ferramenta), null));
        when(clienteMcp.getClientCapabilities()).thenReturn(McpSchema.ClientCapabilities.builder().build());
        when(clienteMcp.getClientInfo()).thenReturn(new McpSchema.Implementation("ai-service", "1"));
        when(embedding.embed(anyString())).thenReturn(new float[] {1, 0});
        when(chat.getOptions()).thenReturn(ToolCallingChatOptions.builder().build());
        when(chat.call(any(Prompt.class))).thenReturn(respostaSimulada("Resposta."));

        var servico = new PerguntaService(ChatClient.builder(chat), vectorStore, chatMemory, List.of(clienteMcp));
        servico.responder("Quem está cadastrado?", "conversa-teste");

        var prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chat).call(prompt.capture());
        assertThat(prompt.getValue().getOptions()).isInstanceOfSatisfying(ToolCallingChatOptions.class,
                opcoes -> assertThat(opcoes.getToolCallbacks()).singleElement().satisfies(callback ->
                        assertThat(callback.getToolDefinition().name()).endsWith("listar_funcionarios")));
    }

    private String enviarPergunta(String json) throws Exception {
        String resposta = mvc.perform(post("/perguntas").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(resposta, "$.conversaId");
    }

    private ChatResponse respostaSimulada(String resposta) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(resposta))));
    }

    private MockMultipartFile arquivoTexto(String nome, String texto) {
        return new MockMultipartFile("arquivo", nome, "text/plain", texto.getBytes(StandardCharsets.UTF_8));
    }
}
