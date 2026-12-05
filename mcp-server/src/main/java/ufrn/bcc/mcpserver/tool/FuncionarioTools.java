package ufrn.bcc.mcpserver.tool;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class FuncionarioTools {

    private static final String FUNCIONARIOS = "/funcionarios";
    private static final String FUNCIONARIO_POR_CPF = FUNCIONARIOS + "/{cpf}";
    private static final ParameterizedTypeReference<List<Funcionario>> LISTA_FUNCIONARIOS =
            new ParameterizedTypeReference<>() {};

    private final RestClient funcionariosApi;

    public FuncionarioTools(@LoadBalanced RestClient.Builder builder,
                            @Value("${app.funcionarios.service-id}") String servico) {
        var httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        funcionariosApi = builder.baseUrl("http://" + servico).requestFactory(requestFactory).build();
    }

    @Tool(name = "listar_funcionarios", description = "Lista os funcionários cadastrados no Service Alpha.")
    public List<Funcionario> listarFuncionarios() {
        return funcionariosApi.get().uri(FUNCIONARIOS).retrieve().requiredBody(LISTA_FUNCIONARIOS);
    }

    @Tool(name = "buscar_funcionario", description = "Busca um funcionário pelo CPF.")
    public Funcionario buscarFuncionario(
            @ToolParam(description = "CPF do funcionário, com 11 dígitos e sem pontuação") String cpf) {
        return funcionariosApi.get().uri(FUNCIONARIO_POR_CPF, validarCpf(cpf))
                .retrieve().requiredBody(Funcionario.class);
    }

    @Tool(name = "cadastrar_funcionario", description = "Cadastra um novo funcionário no Service Alpha.")
    public String cadastrarFuncionario(
            @ToolParam(description = "CPF válido com 11 dígitos e sem pontuação") String cpf,
            @ToolParam(description = "Nome do funcionário") String nome,
            @ToolParam(description = "Salário do funcionário em reais, maior ou igual a zero") BigDecimal salario,
            @ToolParam(description = "Telefone com 10 a 15 dígitos e + opcional", required = false) String numeroTelefone,
            @ToolParam(description = "Endereço de e-mail", required = false) String email) {
        var cadastro = new CadastroFuncionario(validarCpf(cpf), nome, salario, numeroTelefone, email);
        return funcionariosApi.post().uri(FUNCIONARIOS)
                .contentType(MediaType.APPLICATION_JSON).body(cadastro)
                .retrieve().requiredBody(String.class);
    }

    @Tool(name = "atualizar_funcionario", description = """
            Substitui os dados editáveis de um funcionário pelo CPF.
            Envie o nome, o salário e os contatos que devem constar no cadastro. Contatos omitidos são limpos.
            """)
    public Funcionario atualizarFuncionario(
            @ToolParam(description = "CPF do funcionário, com 11 dígitos e sem pontuação") String cpf,
            @ToolParam(description = "Nome que deve constar no cadastro") String nome,
            @ToolParam(description = "Salário que deve constar no cadastro, maior ou igual a zero") BigDecimal salario,
            @ToolParam(description = "Telefone que deve constar no cadastro", required = false) String numeroTelefone,
            @ToolParam(description = "E-mail que deve constar no cadastro", required = false) String email) {
        var atualizacao = new AtualizacaoFuncionario(nome, salario, numeroTelefone, email);
        return funcionariosApi.put().uri(FUNCIONARIO_POR_CPF, validarCpf(cpf))
                .contentType(MediaType.APPLICATION_JSON).body(atualizacao)
                .retrieve().requiredBody(Funcionario.class);
    }

    @Tool(name = "excluir_funcionario", description = "Exclui o cadastro de um funcionário pelo CPF.")
    public String excluirFuncionario(
            @ToolParam(description = "CPF do funcionário que será excluído, com 11 dígitos e sem pontuação") String cpf) {
        funcionariosApi.delete().uri(FUNCIONARIO_POR_CPF, validarCpf(cpf)).retrieve().toBodilessEntity();
        return "Funcionário excluído com sucesso.";
    }

    private static String validarCpf(String cpf) {
        if (cpf == null || !cpf.matches("[0-9]{11}")) {
            throw new IllegalArgumentException("Informe um CPF com 11 dígitos e sem pontuação.");
        }
        return cpf;
    }

    public record Funcionario(String cpf, String nome, BigDecimal salario, String numeroTelefone, String email) {
    }

    private record CadastroFuncionario(String cpf, String nome, BigDecimal salario, String numeroTelefone, String email) {
    }

    private record AtualizacaoFuncionario(String nome, BigDecimal salario, String numeroTelefone, String email) {
    }
}
