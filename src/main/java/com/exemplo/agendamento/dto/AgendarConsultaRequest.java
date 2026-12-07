package com.exemplo.agendamento.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.OffsetDateTime;

public record AgendarConsultaRequest(
        @NotNull @Positive Long pacienteId,
        @NotNull @Positive Long medicoId,
        @Schema(description = "Início da consulta (ISO-8601 com fuso, em minuto exato: "
                        + "segundos são rejeitados). A consulta dura 30 minutos.",
                example = "2030-01-15T14:00:00-03:00")
        @NotNull @MinutoCheio OffsetDateTime inicio
) {
}
