package com.exemplo.agendamento.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record AceiteRequest(
        @Schema(description = "Id da versão do documento que o paciente leu e aceitou", example = "1")
        @NotNull Long documentoId
) {
}
