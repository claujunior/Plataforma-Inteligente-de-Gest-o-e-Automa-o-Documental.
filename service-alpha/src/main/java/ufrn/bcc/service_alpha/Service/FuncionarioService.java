package ufrn.bcc.service_alpha.Service;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ufrn.bcc.service_alpha.Dto.AtualizarFuncionarioRequest;
import ufrn.bcc.service_alpha.Dto.CadastrarFuncionarioRequest;
import ufrn.bcc.service_alpha.Model.Funcionario;
import ufrn.bcc.service_alpha.Repository.FuncionarioRepository;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class FuncionarioService {

    private static final String CIRCUITO_LEITURA = "funcionarios-leitura";
    private static final String CIRCUITO_ESCRITA = "funcionarios-escrita";

    private final FuncionarioRepository funcionarioRepository;
    private final EntityManager entityManager;

    public FuncionarioService(FuncionarioRepository funcionarioRepository, EntityManager entityManager) {
        this.funcionarioRepository = funcionarioRepository;
        this.entityManager = entityManager;
    }

    @CircuitBreaker(name = CIRCUITO_LEITURA)
    public List<Funcionario> listar() {
        return funcionarioRepository.findAll(Sort.by("nome", "cpf"));
    }

    @CircuitBreaker(name = CIRCUITO_LEITURA)
    public Funcionario buscar(String cpf) {
        return buscarPorCpf(cpf);
    }

    @CircuitBreaker(name = CIRCUITO_ESCRITA)
    @Transactional
    public Funcionario cadastrar(CadastrarFuncionarioRequest request) {
        Funcionario funcionario = new Funcionario(
                request.cpf(), request.nome(), request.numeroTelefone(),
                request.email(), request.salario());
        entityManager.persist(funcionario);
        return funcionario;
    }

    @CircuitBreaker(name = CIRCUITO_ESCRITA)
    @Transactional
    public Funcionario atualizar(String cpf, AtualizarFuncionarioRequest request) {
        Funcionario funcionario = buscarPorCpf(cpf);
        funcionario.setNome(request.nome());
        funcionario.setSalario(request.salario());
        funcionario.setNumeroTelefone(request.numeroTelefone());
        funcionario.setEmail(request.email());
        return funcionario;
    }

    @CircuitBreaker(name = CIRCUITO_ESCRITA)
    @Transactional
    public void excluir(String cpf) {
        funcionarioRepository.delete(buscarPorCpf(cpf));
    }

    private Funcionario buscarPorCpf(String cpf) {
        return funcionarioRepository.findById(cpf)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Funcionário não encontrado."));
    }
}
