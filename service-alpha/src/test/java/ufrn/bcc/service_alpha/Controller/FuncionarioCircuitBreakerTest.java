package ufrn.bcc.service_alpha.Controller;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.springboot3.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.server.ResponseStatusException;
import ufrn.bcc.service_alpha.Dto.AtualizarFuncionarioRequest;
import ufrn.bcc.service_alpha.Dto.CadastrarFuncionarioRequest;
import ufrn.bcc.service_alpha.Exception.GlobalExceptionHandler;
import ufrn.bcc.service_alpha.Model.Funcionario;
import ufrn.bcc.service_alpha.Repository.FuncionarioRepository;
import ufrn.bcc.service_alpha.Service.FuncionarioService;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FuncionarioCircuitBreakerTest {

    private static final String CPF = "52998224725";
    private static final Sort ORDENACAO = Sort.by("nome", "cpf");
    private FuncionarioRepository repository;
    private EntityManager entityManager;
    private PlatformTransactionManager transactionManager;
    private CircuitBreakerRegistry registry;
    private FuncionarioController controller;
    private AnnotationConfigApplicationContext context;

    @BeforeEach
    void preparar() {
        repository = mock(FuncionarioRepository.class);
        entityManager = mock(EntityManager.class);
        transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenAnswer(chamada -> new SimpleTransactionStatus());
        var config = CircuitBreakerConfig.custom()
                .slidingWindowSize(2)
                .minimumNumberOfCalls(2)
                .failureRateThreshold(50)
                .ignoreExceptions(ResponseStatusException.class, DataIntegrityViolationException.class)
                .build();
        registry = CircuitBreakerRegistry.of(config);
        context = new AnnotationConfigApplicationContext();
        context.register(AopAutoConfiguration.class, CircuitBreakerAutoConfiguration.class, Transacoes.class,
                FuncionarioController.class, FuncionarioService.class);
        context.registerBean(FuncionarioRepository.class, () -> repository);
        context.registerBean(EntityManager.class, () -> entityManager);
        context.registerBean(PlatformTransactionManager.class, () -> transactionManager);
        context.registerBean(CircuitBreakerRegistry.class, () -> registry);
        context.refresh();
        controller = context.getBean(FuncionarioController.class);
    }

    @AfterEach
    void fecharContexto() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    void falhasDeLeituraAbremSomenteOCircuitoDeLeitura() {
        when(repository.findAll(ORDENACAO)).thenThrow(new DataAccessResourceFailureException("Banco indisponivel."));

        for (int i = 0; i < 2; i++) {
            assertThrows(DataAccessResourceFailureException.class, controller::listar);
        }
        assertThrows(CallNotPermittedException.class, controller::listar);
        verify(repository, times(2)).findAll(ORDENACAO);

        var request = cadastro();
        var funcionario = funcionario();
        when(repository.findById(CPF)).thenReturn(Optional.of(funcionario));

        assertThat(controller.cadastrar(request).getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(controller.atualizar(CPF, atualizacao())).isSameAs(funcionario);
        controller.excluir(CPF);
        verify(repository).delete(funcionario);
        assertThat(registry.circuitBreaker("funcionarios-leitura").getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(registry.circuitBreaker("funcionarios-escrita").getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    void falhasNoCommitAbremSomenteOCircuitoDeEscrita() {
        var request = cadastro();
        var erro = new DataAccessResourceFailureException("Banco indisponivel no commit.");
        doThrow(erro).doThrow(erro).doNothing().when(transactionManager).commit(any());

        for (int i = 0; i < 2; i++) {
            assertThrows(DataAccessResourceFailureException.class, () -> controller.cadastrar(request));
        }
        assertThrows(CallNotPermittedException.class, () -> controller.cadastrar(request));
        verify(entityManager, times(2)).persist(any(Funcionario.class));
        verify(transactionManager, times(2)).commit(any());
        when(repository.findAll(ORDENACAO)).thenReturn(List.of(funcionario()));

        assertThat(controller.listar()).hasSize(1);
        assertThat(registry.circuitBreaker("funcionarios-escrita").getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(registry.circuitBreaker("funcionarios-leitura").getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    void funcionarioNaoEncontradoNaoAbreCircuitoDeLeitura() {
        when(repository.findById(CPF)).thenReturn(Optional.empty());

        for (int i = 0; i < 3; i++) {
            var erro = assertThrows(ResponseStatusException.class, () -> controller.buscar(CPF));
            assertThat(erro.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }

        var circuito = registry.circuitBreaker("funcionarios-leitura");
        assertThat(circuito.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(circuito.getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void duplicidadeNaoAbreCircuitoDeEscrita() {
        var request = cadastro();
        var erro = new DataIntegrityViolationException("CPF ja cadastrado.");
        doThrow(erro).when(entityManager).persist(any(Funcionario.class));

        for (int i = 0; i < 3; i++) {
            assertThat(assertThrows(DataIntegrityViolationException.class,
                    () -> controller.cadastrar(request))).isSameAs(erro);
        }

        var circuito = registry.circuitBreaker("funcionarios-escrita");
        assertThat(circuito.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(circuito.getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void circuitoDeEscritaAbertoBloqueiaCadastroAtualizacaoEExclusao() {
        registry.circuitBreaker("funcionarios-escrita").transitionToOpenState();

        assertThrows(CallNotPermittedException.class, () -> controller.cadastrar(cadastro()));
        assertThrows(CallNotPermittedException.class, () -> controller.atualizar(CPF, atualizacao()));
        assertThrows(CallNotPermittedException.class, () -> controller.excluir(CPF));

        verifyNoInteractions(repository, entityManager, transactionManager);
    }

    @Test
    void circuitoDeLeituraAbertoBloqueiaAsDuasConsultasEResponde503() throws Exception {
        registry.circuitBreaker("funcionarios-leitura").transitionToOpenState();

        assertThrows(CallNotPermittedException.class, () -> controller.buscar(CPF));
        var mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler()).build();

        mvc.perform(get("/funcionarios"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("Servico de funcionarios temporariamente indisponivel. Tente novamente em instantes."));

        verifyNoInteractions(repository, entityManager, transactionManager);
    }

    private CadastrarFuncionarioRequest cadastro() {
        return new CadastrarFuncionarioRequest(CPF, "Ana Silva", new BigDecimal("3500.00"), null, null);
    }

    private AtualizarFuncionarioRequest atualizacao() {
        return new AtualizarFuncionarioRequest("Ana Souza", new BigDecimal("4200.50"), null, null);
    }

    private Funcionario funcionario() {
        return new Funcionario(CPF, "Ana Silva", null, null, new BigDecimal("3500.00"));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class Transacoes {
    }
}
