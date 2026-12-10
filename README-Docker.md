# Projeto completo no Docker Compose (teste local)

O `compose.yaml` executa Config Server, tres Eureka, Redis, PostgreSQL lider e follower, Service Alpha, MCP Server, API Gateway, Prometheus e Grafana. O perfil `ai` habilita o AIservice. Todos usam a rede padrao do projeto. As imagens Java usam Maven na construcao e Java 21 JRE na execucao.

## Iniciar

Abra o Docker Desktop, aguarde o mecanismo iniciar e execute:

```cmd
cd C:\Users\claud\Downloads\distribuidos3
.\iniciar-docker.cmd
```

O script valida o Compose, constroi as imagens dos servicos habilitados e prepara a replica. Na primeira vez, ele copia os dados do lider para o volume do follower e aguarda a replicacao. Nas proximas execucoes, reutiliza esse volume. As imagens discovery-2 e discovery-3 reutilizam a imagem construida por discovery-1. O Config Server do Compose carrega os arquivos da pasta local `configuration`. O script verifica a prontidao do Service Alpha pelo Gateway. Com o perfil `ai`, tambem aguarda o Alpha conseguir encaminhar uma chamada ao AIservice.

Depois que o volume da replica estiver preparado, estes comandos tambem podem ser usados para reconstruir e subir o Compose:

```sh
docker compose build
docker compose up -d --no-build --wait --wait-timeout 600
```

Este arquivo ainda esta configurado para desenvolvimento local. Antes de usar na VPS, ajuste autenticacao do banco e das APIs, HTTPS, backups e exposicao de portas. As portas publicadas estao limitadas a 127.0.0.1 e o banco continua sem senha, conforme o ambiente local anterior. Elas nao ficam automaticamente acessiveis pela internet.

## Incluir o AIservice

Crie um arquivo `.env` na raiz, ao lado de `compose.yaml`, e substitua o valor de exemplo pela sua chave da OpenAI.

```dotenv
COMPOSE_PROFILES=ai
OPENAI_API_KEY=sua_chave_aqui
```

Execute `iniciar-docker.cmd` para subir o projeto com o AIservice. Se o projeto ja estiver rodando, `docker compose up -d --build --wait ai-service` atualiza o AIservice e aguarda sua inicializacao.

O AIservice usa o Config Server e abre a sessao Streamable HTTP em `http://172.29.103.10:8081/mcp`. O Compose reserva esse IP para o `mcp-server` na rede do projeto. Use `MCP_SERVER_URL` para definir outro endereco base. Se a rede do projeto ja existir com a configuracao anterior, recrie-a com `docker compose --profile ai down` e depois suba o projeto novamente. O MCP Server carrega `configuration/mcp-server.properties` pelo Config Server e usa o Eureka para descobrir `service-alpha` e chamar o CRUD de funcionarios. Use `http://127.0.0.1:8091/actuator/health/readiness` para verificar a inicializacao. As chamadas externas ao AIservice podem usar o Gateway na porta `30080`, por exemplo `POST /aiservice/perguntas`.

## Ordem e saude

```text
Config Server saudavel
        |
Tres Eureka saudaveis (iniciam juntos)
        |
Redis e PostgreSQL saudaveis (podem iniciar juntos)
        |
PostgreSQL follower recebendo alteracoes do lider
        |
Service Alpha saudavel
        |-- MCP Server saudavel --> AIservice (perfil ai)
        |
        `-- Gateway saudavel (tambem aguarda o Redis) --> Prometheus saudavel --> Grafana
```

`depends_on` com `condition: service_healthy` espera o healthcheck da dependencia. O `iniciar-docker.cmd` aguarda a replicacao antes de iniciar Alpha e Gateway. As verificacoes Java consultam o Actuator readiness com curl.

A readiness do Config Server verifica a configuracao do Alpha; a do Alpha inclui banco; a do Gateway inclui Redis. Se a dependencia nao ficar saudavel, os dependentes nao iniciam. O script pode encerrar com erro ou exceder 600 segundos; os containers que ja iniciaram permanecem disponiveis para diagnostico.

Essa ordem vale para a inicializacao feita pelo Compose. O reinicio automatico pelo Docker usa restart: unless-stopped e nao reexecuta todo esse fluxo de dependencia; as aplicacoes precisam continuar tratando falhas de conexao durante a execucao.

## Enderecos

- Gateway: http://127.0.0.1:30080/service-alpha/teste
- CRUD: http://127.0.0.1:30080/service-alpha/funcionarios
- Refresh do Alpha: POST http://127.0.0.1:30080/service-alpha/actuator/refresh
- Eureka 1: http://127.0.0.1:30761
- MCP Server: http://127.0.0.1:8081/mcp
- Config Server: http://127.0.0.1:8888/service-alpha/default
- Prometheus: http://127.0.0.1:30900/targets
- Grafana: http://127.0.0.1:30300
- PostgreSQL local: 127.0.0.1:5432, banco distribuidos3, usuario postgres, sem senha.
- PostgreSQL follower: `postgres-follower:5432`, acessivel na rede do Compose.
- Redis local: 127.0.0.1:6379.

Alpha e Eureka 2/3 nao publicam portas no computador. Eles sao acessados pelo nome do servico na rede Docker.

Se os recursos Kubernetes ainda estiverem ativos, pare-os antes para liberar as portas 30080, 30761 e 30900:

```sh
kubectl --context docker-desktop -n distribuidos3-lab scale deployment,statefulset --all --replicas=0
```

Esse comando nao exclui PVCs. O Compose nao para nem altera o Kubernetes automaticamente.

## Configuracao e metricas

O Gateway e os servidores Eureka carregam `docker/application-container.properties` pelo Compose. O `service-alpha` carrega seu proprio `application.properties`, que define os limites de upload, e usa `CONFIG_SERVER_URL` para acessar o Config Server dentro do Docker.

SPRING_APPLICATION_JSON no Compose fornece os enderecos internos do Eureka, Redis e PostgreSQL. O perfil `native` do Config Server no Docker le a pasta `configuration` montada em modo somente leitura.

As metricas do Gateway, Alpha e dos tres Eureka ficam em /actuator/prometheus. Com o perfil `ai` ativo, o Prometheus descobre o AIservice pelo DNS da rede Docker e coleta suas metricas no mesmo endpoint. Alpha preserva refresh. Config Server continua fora da coleta.

Edite docker/prometheus.yml para mudar os alvos de coleta. Ele e montado em /etc/prometheus/prometheus.yml no Prometheus. Depois de alterar esse arquivo:

```sh
docker compose restart prometheus
```

## Grafana

O `iniciar-docker.cmd` sobe o Grafana junto com o projeto. Se o projeto ja estiver rodando, adicione o Grafana com `docker compose up -d --wait grafana`.

Abra [Grafana](http://127.0.0.1:30300) e entre com o usuario `admin` e a senha inicial `admin`. Para definir outra senha inicial, configure `GRAFANA_ADMIN_PASSWORD` antes da primeira subida. O volume `grafana-data` guarda as contas e os paineis criados no Grafana.

O painel **Métricas dos serviços** mostra disponibilidade da coleta, requisicoes HTTP, respostas 5xx e memoria heap. O Grafana consulta a fonte Prometheus em `http://prometheus:9090` pela rede do Compose. Os graficos de trafego aparecem conforme os servicos recebem requisicoes.

O painel [Circuit Breaker do Service Alpha](http://127.0.0.1:30300/d/distribuidos3-circuit-breaker/circuit-breaker-do-service-alpha?from=now-10m&to=now&refresh=5s) se atualiza a cada 5 segundos, com coleta do Alpha a cada 2 segundos. A linha do tempo mostra os estados dos circuitos de leitura e escrita. Use a taxa de falhas e as chamadas bloqueadas para acompanhar a abertura durante um teste.

## Reconstruir e atualizar

Execute iniciar-docker.cmd novamente. Docker Compose compara a imagem construida e recria os containers Java cuja imagem mudou, preservando volumes. As tags :compose sao separadas das imagens do Kubernetes.

Para uma reconstrucao sem cache:

```sh
docker compose build --no-cache
docker compose up -d --no-build --wait --wait-timeout 600
```

## Conferir e parar

```sh
docker compose ps
docker compose logs --tail 80 config-server
docker compose logs --tail 80 discovery-1
docker compose logs --tail 80 service-alpha
docker compose exec redis redis-cli ping
docker compose exec postgres psql -U postgres -d distribuidos3 -c "SELECT current_database();"
docker compose exec postgres psql -U postgres -d distribuidos3 -c "SELECT state, sync_state FROM pg_stat_replication;"
docker compose --profile ai stop
```

`parar-docker.cmd` para os servicos do projeto, incluindo o MCP Server e o AIservice, e preserva os volumes.

Para rodar os scripts por outro comando, use `iniciar-docker.cmd --sem-pausa` e `parar-docker.cmd --sem-pausa`. Ambos retornam um codigo diferente de zero em caso de falha.

## Testar o Alpha pelo Gateway

Com o Compose iniciado, execute na raiz do repositorio:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\testar-alpha-gateway.ps1
```

O script usa `curl.exe` em `http://127.0.0.1:30080/service-alpha` para testar `/teste`, o CRUD de funcionarios, o Actuator e as duas rotas de IA do Alpha. Ele cadastra e remove um funcionario ficticio e confirma as alteracoes na replica. Na IA, o teste envia um documento ficticio para indexacao e uma pergunta ao modelo, usando o perfil `ai` e a chave configurada. Para rodar com o perfil padrao, acrescente `-SemIA`. Se o Gateway estiver em outro endereco, passe `-Gateway http://127.0.0.1:8080` com a porta em uso. O script retorna codigo `1` se algum cenario falhar.

## Dados

Com o projeto iniciado, rode `service-alpha\scripts\popular-funcionarios.cmd` na raiz do repositorio para cadastrar 10 funcionarios ficticios pelo Gateway usando `curl.exe`. Ao repetir o comando, o script pula os cadastros que retornarem conflito.

O nome do projeto continua distribuidos3 e os volumes redis-data e postgres-data foram mantidos. Isso permite reutilizar os volumes do Compose anterior, sem altera-los para recriar o banco.

O follower tem o volume `postgres-follower-data`. O script prepara uma copia apenas se o volume estiver vazio. Se houver arquivos de outro banco nesse volume, a inicializacao para e preserva os arquivos.

Prometheus usa o novo volume prometheus-data, com retencao de 7 dias ou 4GB. Volumes do Kubernetes sao separados: esta mudanca nao copia os funcionarios nem o historico de metricas que estavam no cluster. Se houver dados importantes la, e necessario exportar e importar separadamente antes de abandonar esse ambiente.

Nao execute docker compose down -v nem remova volumes para apenas parar o projeto. Os limites de memoria e CPU do Compose foram definidos por container, como no laboratorio Kubernetes.

Referencia sobre a ordem: https://docs.docker.com/compose/how-tos/startup-order/
