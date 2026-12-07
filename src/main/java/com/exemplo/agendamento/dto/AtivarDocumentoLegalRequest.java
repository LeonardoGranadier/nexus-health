package com.exemplo.agendamento.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

public record AtivarDocumentoLegalRequest(
        @Schema(description = "Quando a versão entra em vigor (ISO-8601 com fuso). Omitido: imediatamente. "
                + "Não pode estar no passado e deve ser posterior à vigência das versões já ativadas do mesmo tipo.",
                example = "2030-02-01T00:00:00-03:00")
        OffsetDateTime vigenteDesde
) {
}
