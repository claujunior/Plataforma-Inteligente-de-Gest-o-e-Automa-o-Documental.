package ufrn.bcc.aiservice.service;

import java.util.List;

import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import ufrn.bcc.aiservice.dto.DocumentoResponse;

@Service
public class
DocumentoService {

    private final VectorStore vectorStore;
    private final TokenTextSplitter splitter = TokenTextSplitter.builder()
            .withChunkSize(500)
            .withMinChunkLengthToEmbed(0)
            .build();

    public DocumentoService(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    public DocumentoResponse indexar(MultipartFile arquivo) {
        if (arquivo.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Envie um arquivo com conteúdo.");
        }

        Resource recurso = arquivo.getResource();
        List<Document> chunks = splitter.apply(extrairTexto(recurso));
        if (chunks.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "O arquivo não contém texto que possa ser indexado.");
        }

        try {
            vectorStore.add(chunks);
        } catch (RuntimeException falha) {
            vectorStore.delete(chunks.stream().map(Document::getId).toList());
            throw falha;
        }

        String nome = StringUtils.hasText(recurso.getFilename()) ? recurso.getFilename() : "arquivo";
        return new DocumentoResponse(nome, chunks.size());
    }

    private List<Document> extrairTexto(Resource recurso) {
        try {
            return new TikaDocumentReader(recurso).read();
        } catch (RuntimeException falha) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "Não foi possível extrair o texto do arquivo.", falha);
        }
    }
}
