package com.exemplo.agendamento.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record FeriasRequest(
        @Schema(description = "Primeiro dia de férias", example = "2030-07-01") @NotNull LocalDate dataInicio,
        @Schema(description = "Último dia de férias (inclusive)", example = "2030-07-15") @NotNull LocalDate dataFim,
        @Schema(description = "Observação (opcional)", example = "Férias de julho") @Size(max = 255) String motivo
) {
}
