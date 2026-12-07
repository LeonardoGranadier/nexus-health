package com.exemplo.agendamento.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record HorariosDisponiveisResponse(
        Long medicoId,
        LocalDate de,
        LocalDate ate,
        @Schema(example = "America/Sao_Paulo") String fusoHorario,
        @Schema(example = "30") long duracaoMinutos,
        List<Horario> horarios
) {

    public record Horario(
            @Schema(example = "2030-01-15T09:00:00-03:00") OffsetDateTime inicio,
            @Schema(example = "2030-01-15T09:30:00-03:00") OffsetDateTime fim) {
    }
}
