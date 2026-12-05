package ufrn.bcc.aiservice.controller;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import ufrn.bcc.aiservice.dto.PerguntaRequest;
import ufrn.bcc.aiservice.dto.PerguntaResponse;
import ufrn.bcc.aiservice.service.PerguntaService;

@RestController
public class PerguntaController {

    private final PerguntaService perguntaService;

    public PerguntaController(PerguntaService perguntaService) {
        this.perguntaService = perguntaService;
    }

    @PostMapping("/perguntas")
    public PerguntaResponse responder(@Valid @RequestBody PerguntaRequest request) {
        String conversaId = identificarConversa(request);
        String resposta = perguntaService.responder(request.pergunta(), conversaId);
        return new PerguntaResponse(resposta, conversaId);
    }

    private String identificarConversa(PerguntaRequest request) {
        if (StringUtils.hasText(request.usuario())) {
            return "conversation-" + request.usuario().strip();
        }
        return StringUtils.hasText(request.conversaId()) ? request.conversaId().strip() : UUID.randomUUID().toString();
    }
}
