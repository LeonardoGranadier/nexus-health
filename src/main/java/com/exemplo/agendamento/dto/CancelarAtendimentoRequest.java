package com.exemplo.agendamento.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CancelarAtendimentoRequest(
        @Schema(example = "Paciente desistiu e foi embora")
        @NotBlank @Size(max = 255) String motivo
) {
}
