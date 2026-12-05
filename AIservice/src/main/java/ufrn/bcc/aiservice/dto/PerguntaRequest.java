package ufrn.bcc.aiservice.dto;

import jakarta.validation.constraints.NotBlank;

public record PerguntaRequest(@NotBlank String pergunta, String usuario, String conversaId) {}
