package com.exemplo.agendamento.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;

public record ReagendarConsultaRequest(
        @Schema(description = "Novo início da consulta (ISO-8601 com fuso, em minuto exato: "
                        + "segundos são rejeitados). A consulta continua durando 30 minutos.",
                example = "2030-01-16T10:00:00-03:00")
        @NotNull @MinutoCheio OffsetDateTime novoInicio,
        @Schema(description = "Motivo do reagendamento (opcional)", example = "Paciente pediu outro horário")
        @Size(max = 255) String motivo
) {
}
