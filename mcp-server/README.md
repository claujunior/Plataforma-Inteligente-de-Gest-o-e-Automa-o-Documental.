# MCP Server de Contabilidade

Servidor Spring Boot com Java 21 e Spring AI. O endpoint MCP usa Streamable HTTP e fica em `http://localhost:8081/mcp`.

O Config Server entrega `mcp-server.properties`. No Docker Compose, ele lê o arquivo da pasta local `configuration`. Use `CONFIG_SERVER_URL` para mudar o endereço padrão `http://localhost:8888`.

## Executar com Maven

Com o Config Server e o Eureka rodando, e o `service-alpha` registrado nesse Eureka, execute no Windows, na pasta `mcp-server`:

```powershell
.\mvnw.cmd spring-boot:run
```

O MCP Server se registra com o nome `mcp-server`. A configuração central fornece os endereços locais do Eureka, e o Compose fornece os endereços do cluster na rede interna.

## Executar com Docker

Na raiz do repositório, execute `iniciar-docker.cmd` para subir o MCP Server com o projeto e `parar-docker.cmd` para parar os contêineres.

## Testar as ferramentas

Abra o MCP Inspector com `npx -y @modelcontextprotocol/inspector`. Selecione **Streamable HTTP**, informe `http://localhost:8081/mcp` e, na aba **Tools**, liste as ferramentas. Para testar uma consulta, chame `buscar_funcionario` com o `cpf` de um funcionário cadastrado.

## Ferramentas de funcionários

O MCP Server usa Spring Cloud LoadBalancer para descobrir `service-alpha` no Eureka e chamar seu CRUD diretamente. Use `FUNCIONARIOS_SERVICE_ID` caso o Alpha tenha outro nome no registro.

| Ferramenta | Método e caminho no Service Alpha |
| --- | --- |
| `listar_funcionarios` | `GET /funcionarios` |
| `buscar_funcionario` | `GET /funcionarios/{cpf}` |
| `cadastrar_funcionario` | `POST /funcionarios` |
| `atualizar_funcionario` | `PUT /funcionarios/{cpf}` |
| `excluir_funcionario` | `DELETE /funcionarios/{cpf}` |

Use o CPF com 11 dígitos e sem pontuação. Para cadastrar, informe `cpf`, `nome` e `salario`. Para atualizar, informe esses mesmos campos e envie `numeroTelefone` e `email` se quiser mantê-los. O `PUT` substitui os campos editáveis e limpa os contatos omitidos.
