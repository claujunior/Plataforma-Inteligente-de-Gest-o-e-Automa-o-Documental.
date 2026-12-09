# Plataforma Inteligente de Gestão e Automação Documental

Backend em Java 21 e Spring Boot para consultar documentos em linguagem natural e operar um cadastro de funcionários. Uma pergunta sobre uma regra de prestação de contas usa trechos dos documentos enviados. Uma pergunta sobre um funcionário pode acionar a API de cadastro e buscar o registro no PostgreSQL. Os dois caminhos passam pelo mesmo serviço de IA.

O projeto está em desenvolvimento. A geração de planilhas e relatórios de gastos é um objetivo do produto. A versão atual expõe APIs para cadastro, indexação de documentos e respostas em texto.

## Como funciona

```mermaid
flowchart TD
    U["Cliente HTTP"] --> G["API Gateway"]
    G -->|Cadastro via REST| F["Service Alpha"]
    G -->|Documentos e perguntas| A["AIservice"]
    A -->|Texto para indexação e perguntas com contexto| O["OpenAI"]
    A -->|Consulta semântica| V["Índice vetorial em memória"]
    A -->|Ferramentas via MCP| M["MCP Server"]
    M -->|Cadastro via REST| F
    F -->|Gravações| P["PostgreSQL líder"]
    P -->|Replicação| R["PostgreSQL réplica"]
    F -->|Consultas| R
```

### Perguntas sobre documentos

1. O cliente envia um arquivo para `POST /aiservice/documentos`. O Apache Tika extrai o texto e o serviço o divide em trechos com tamanho-alvo de 500 tokens. Um modelo de embeddings representa cada trecho como um vetor, armazenado no índice da instância.
2. Quando chega uma pergunta, o Spring AI busca até quatro trechos relevantes, com similaridade mínima configurada em 0,30. O modelo recebe esse contexto e o histórico da conversa para formular a resposta em português. Essa técnica é conhecida como *retrieval-augmented generation* (RAG).
3. A resposta inclui um `conversaId`. Reutilize esse identificador para fazer uma pergunta de acompanhamento. A memória mantém até dez mensagens por conversa. O índice de documentos é compartilhado pela instância e tanto o índice quanto o histórico são limpos ao reiniciar o serviço.

### Perguntas sobre funcionários

Com a integração MCP habilitada, o AIservice localiza o MCP Server no Eureka. O Spring AI abre uma sessão Streamable HTTP com a instância escolhida na inicialização e disponibiliza as ferramentas ao modelo. O servidor MCP localiza o Service Alpha no Eureka e chama a mesma API REST usada pelos demais clientes. As regras de cadastro e a persistência ficam concentradas no Alpha.

| Ferramenta MCP | Operação no Service Alpha |
| --- | --- |
| `listar_funcionarios` | `GET /funcionarios` |
| `buscar_funcionario` | `GET /funcionarios/{cpf}` |
| `cadastrar_funcionario` | `POST /funcionarios` |
| `atualizar_funcionario` | `PUT /funcionarios/{cpf}` |
| `excluir_funcionario` | `DELETE /funcionarios/{cpf}` |

O cadastro exige CPF, nome e salário e aceita telefone e e-mail. A atualização por `PUT` substitui os campos editáveis, inclusive os contatos. O serviço responde com `404` para registros inexistentes e `409` para duplicidades.

## Componentes do backend

| Módulo | Responsabilidade |
| --- | --- |
| [AIservice](AIservice/) | Recebe arquivos e perguntas, recupera trechos, mantém o histórico e integra o modelo da OpenAI às ferramentas MCP. |
| [mcp-server](mcp-server/) | Publica cinco ferramentas pelo Model Context Protocol, usando Streamable HTTP e Spring Cloud LoadBalancer. |
| [service-alpha](service-alpha/) | Implementa o cadastro em Spring Data JPA, aplica migrações Flyway e direciona transações de leitura para a réplica e de escrita para o líder. |
| [ApiGateway](ApiGateway/) | Encaminha requisições aos serviços registrados, aplica um limite de requisições compartilhado via Redis e configura novas tentativas para operações GET. |
| [discovery-server](discovery-server/) | Executa o registro de serviços Eureka. O Compose configura três instâncias para descoberta dos serviços por nome. |
| [config-server](config-server/) | Distribui as configurações dos serviços. No Compose, o servidor lê os arquivos versionados em [configuration](configuration/). |

O Service Alpha usa circuit breakers independentes para leitura e escrita. Uma falha de gravação pode abrir o circuito de escrita sem bloquear as consultas. O Prometheus coleta métricas do Gateway, do Alpha, das três instâncias Eureka e do AIservice quando o perfil `ai` está ativo.

## Executar localmente no Windows

Use o Docker Desktop com Docker Compose. Na raiz do repositório, com o Docker em execução, rode no PowerShell:

```powershell
.\iniciar-docker.cmd
docker compose ps
```

O script constrói as imagens, inicia as dependências, prepara a réplica do PostgreSQL e aguarda as verificações de saúde. O cadastro funciona com o perfil padrão. Para incluir o assistente, configure `COMPOSE_PROFILES=ai` e `OPENAI_API_KEY` no ambiente local conforme o [guia de execução](README-Docker.md) e rode o mesmo script. Use documentos e cadastros fictícios para experimentar a configuração local. A indexação e a geração de respostas usam a API da OpenAI.

| Recurso local | Endereço |
| --- | --- |
| Cadastro pelo Gateway | `http://127.0.0.1:30080/service-alpha/funcionarios` |
| Estado do serviço de IA, com perfil `ai` | `http://127.0.0.1:8091/actuator/health/readiness` |
| Servidor MCP | `http://127.0.0.1:8081/mcp` |
| Painel Eureka | `http://127.0.0.1:30761` |
| Alvos do Prometheus | `http://127.0.0.1:30900/targets` |

### Consultar o cadastro

```powershell
$gateway = 'http://127.0.0.1:30080'
Invoke-RestMethod "$gateway/service-alpha/funcionarios"
```

Em um banco vazio, a listagem retorna uma lista vazia. Para experimentar busca e ordenação com dados de exemplo, o repositório inclui o script opcional [popular-funcionarios.cmd](service-alpha/scripts/popular-funcionarios.cmd), que cadastra dez funcionários fictícios.

### Consultar um documento pelo assistente

Com o perfil `ai` ativo, o exemplo abaixo cria um texto fictício, envia o arquivo e pergunta sobre uma informação que só aparece nele.

```powershell
$gateway = 'http://127.0.0.1:30080'
$arquivo = Join-Path ([System.IO.Path]::GetTempPath()) ("reembolso-" + [guid]::NewGuid() + ".txt")
Set-Content -LiteralPath $arquivo -Encoding utf8 -Value 'Regra de exemplo. O prazo para enviar o comprovante de reembolso é de 12 dias.'
curl.exe -fsS -F "arquivo=@$arquivo" "$gateway/aiservice/documentos"

$pergunta = @{ pergunta = 'Qual é o prazo para enviar o comprovante de reembolso?' } | ConvertTo-Json
$resposta = Invoke-RestMethod -Method Post -Uri "$gateway/aiservice/perguntas" -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($pergunta))
$resposta | Select-Object resposta, conversaId
```

O upload retorna HTTP `201` com o nome do arquivo e a quantidade de trechos indexados. A pergunta retorna uma resposta em texto e o identificador da conversa. Detalhes sobre formatos, limites de upload e continuidade da conversa estão no [guia do AIservice](AIservice/README.md).

### Parar o ambiente

```powershell
.\parar-docker.cmd
```

O script interrompe os contêineres e preserva os volumes do PostgreSQL, Redis e Prometheus.

## Testar com Chaos Monkey

Com o Docker Compose já rodando e o Alpha do Docker saudável, inicie uma instância local do Alpha na porta `18090`. A instância de teste usa o Config Server e o PostgreSQL publicados pelo Compose. O registro no Eureka fica desativado para que o Gateway continue enviando tráfego ao Alpha do Docker.

```powershell
Set-Location service-alpha
mvn -DskipTests package
if ($LASTEXITCODE -eq 0) {
    $chaosArgs = @(
        '--spring.config.location=file:./src/main/resources/application.properties'
        '--spring.profiles.active=chaos-monkey'
        '--server.address=127.0.0.1'
        '--server.port=18090'
        '--CONFIG_SERVER_URL=http://127.0.0.1:8888'
        '--eureka.client.enabled=false'
        '--spring.flyway.enabled=false'
        '--app.datasource.follower.jdbc-url=jdbc:postgresql://127.0.0.1:5432/distribuidos3'
        '--management.endpoints.web.exposure.include=health,refresh,prometheus,chaosmonkey'
    )
    & "$env:JAVA_HOME\bin\java.exe" -jar target/service-alpha-0.0.1-SNAPSHOT.jar @chaosArgs
}
```

Quando o Alpha terminar de iniciar, use `GET http://127.0.0.1:18090/funcionarios` no JMeter para testar as falhas. Com esse perfil, o Chaos Monkey começa ligado. A cada duas chamadas monitoradas em serviços e controladores REST, ele escolhe entre adicionar de 2 a 5 segundos de latência e lançar uma exceção. O Actuator permite consultar a configuração e ligar ou desligar o cenário.

```powershell
$chaos = 'http://127.0.0.1:18090/actuator/chaosmonkey'
Invoke-RestMethod "$chaos/status"
Invoke-RestMethod "$chaos/assaults"
Invoke-RestMethod -Method Post "$chaos/disable"
Invoke-RestMethod -Method Post "$chaos/enable"
```

O perfil também habilita os testes de CPU, memória e encerramento da aplicação, acionados pelo Actuator com `POST /actuator/chaosmonkey/assaults/runtime/attack`. Essas três ações são executadas na mesma chamada e podem encerrar o processo do Alpha.

## Testes

Três classes reúnem 18 cenários específicos. Os seis testes de RAG usam modelos simulados e exercitam a indexação e o histórico sem consumir a API externa.

| Classe | Cenários cobertos |
| --- | --- |
| `FuncionarioServiceTest` (6) | Ordenação da listagem, busca por CPF, resposta para registro inexistente e operações de cadastro, atualização e exclusão. |
| `FuncionarioCircuitBreakerTest` (6) | Isolamento entre falhas de leitura e de escrita, rejeição de operações com circuito aberto e tratamento de erros de negócio. |
| `RagFluxoTest` (6) | Recuperação do trecho relevante, arquivos vazios ou sem texto, limpeza do índice vetorial e continuidade do histórico da conversa. |
