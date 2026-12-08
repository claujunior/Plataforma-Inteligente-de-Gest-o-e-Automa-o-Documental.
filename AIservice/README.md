# AIservice

Microserviço Spring Boot com Java 21, Maven, OpenAI, MCP Client e RAG sobre documentos enviados por upload.

Defina a variável de ambiente `OPENAI_API_KEY` e execute `.\mvnw.cmd spring-boot:run` dentro da pasta do projeto. Após iniciar, acesse `http://localhost:8091/actuator/health`.

Com `MCP_ENABLED=true`, o AIservice usa o Spring Cloud LoadBalancer para buscar `mcp-server` no Eureka e abrir uma sessão Streamable HTTP com o IP e a porta registrados. O Spring AI mantém a sessão durante a execução da aplicação. O `PerguntaService` disponibiliza as ferramentas ao modelo em `/perguntas`. Use `MCP_SERVER_SERVICE_ID` para trocar o nome do serviço no Eureka e `MCP_SERVER_ENDPOINT` para trocar o caminho padrão `/mcp`.

O AIservice requer o Config Server, disponível por padrão em `http://localhost:8888`. No Docker Compose, o servidor carrega `configuration/AIservice.properties` da pasta local. Use `CONFIG_SERVER_URL` para apontar para outro servidor.

O AIservice registra sua instância no Eureka e consulta o registro para descobrir serviços. Ao executar localmente, as URLs padrão usam as portas `8761`, `8762` e `8763`. O Docker Compose fornece os endereços do cluster na rede interna.

## Indexar um documento

Envie `POST /documentos` como `multipart/form-data`, com o arquivo no campo `arquivo`.

```powershell
curl.exe -F "arquivo=@C:/documentos/manual.pdf" http://localhost:8091/documentos
```

O `TikaDocumentReader` extrai o texto de formatos como PDF com texto, DOCX e TXT. O `TokenTextSplitter` divide o texto em trechos com alvo de 500 tokens e a OpenAI gera os embeddings. A resposta `201 Created` traz o nome do arquivo e a quantidade de chunks indexados.

```json
{"arquivo":"manual.pdf","chunks":4}
```

O limite padrão do arquivo é de 10 MB. Arquivos vazios retornam `400` e arquivos sem texto extraível retornam `422`. O índice fica em memória na instância do AIservice e é limpo quando ela reinicia.

## Perguntar sobre os documentos

Envie uma requisição `POST` para `http://localhost:8091/perguntas` com `Content-Type: application/json`.

```json
{"pergunta":"Qual é o prazo de matrícula segundo o manual?"}
```

O `QuestionAnswerAdvisor` busca trechos relacionados à pergunta nos documentos indexados e os envia ao modelo como contexto. O serviço retorna a resposta no campo `resposta`. Se a pergunta estiver ausente ou em branco, o serviço retorna HTTP `400`.

### Continuar uma conversa

Envie o mesmo `usuario` nas próximas perguntas. Por exemplo, `joana` usa a conversa `conversation-joana`.

```json
{"pergunta":"E qual é o prazo para renovação?","usuario":"joana"}
```

Você também pode enviar apenas `conversaId` para retomar uma conversa. Quando os dois campos são omitidos, o serviço inicia uma conversa e devolve o UUID em `conversaId`. Se ambos forem preenchidos, `usuario` determina a conversa.

O `MessageChatMemoryAdvisor` inclui no prompt as mensagens anteriores da conversa. O `MessageWindowChatMemory` mantém até 10 mensagens por conversa, contando perguntas e respostas. O histórico fica na memória da instância e é limpo quando ela reinicia.
