# AIservice

Microserviço Spring Boot com Java 21, Maven, OpenAI, MCP Client e RAG sobre documentos enviados por upload.

Defina a variável de ambiente `OPENAI_API_KEY` e execute `.\mvnw.cmd spring-boot:run` dentro da pasta do projeto. Após iniciar, acesse `http://localhost:8091/actuator/health`.

Defina `MCP_ENABLED=true` para conectar ao MCP Server. A conexão usa `http://localhost:8081/mcp` por padrão. Ajuste `MCP_SERVER_URL` e `MCP_SERVER_ENDPOINT` conforme necessário.

O AIservice requer o Config Server, disponível por padrão em `http://localhost:8888`. O servidor carrega `configuration/AIservice.properties` do repositório Git configurado. Use `CONFIG_SERVER_URL` para apontar para outro servidor.

Para habilitar o registro no Eureka, defina `EUREKA_ENABLED=true`. O cliente usa as portas locais `8761`, `8762` e `8763` por padrão. Use `EUREKA_URL` para fornecer outra lista de endereços, separados por vírgulas.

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
