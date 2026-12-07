package com.exemplo.agendamento.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record FeriadoRequest(
        @Schema(example = "2030-12-25") @NotNull LocalDate data,
        @Schema(example = "Natal") @NotBlank @Size(max = 120) String descricao
) {
}
