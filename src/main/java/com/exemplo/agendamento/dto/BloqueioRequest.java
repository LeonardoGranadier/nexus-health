package com.exemplo.agendamento.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;

public record BloqueioRequest(
        @Schema(description = "Início do bloqueio (ISO-8601 com fuso, minuto exato)",
                example = "2030-01-15T14:00:00-03:00")
        @NotNull @MinutoCheio OffsetDateTime inicio,
        @Schema(description = "Fim do bloqueio, exclusivo (ISO-8601 com fuso, minuto exato)",
                example = "2030-01-15T18:00:00-03:00")
        @NotNull @MinutoCheio OffsetDateTime fim,
        @Schema(description = "Motivo (opcional)", example = "Congresso médico")
        @Size(max = 255) String motivo
) {
}
