package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.DiaDaSemana;
import com.exemplo.agendamento.domain.TipoIntervalo;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalTime;
import java.util.List;

@Schema(description = "Agenda semanal completa do médico. Substitui a anterior por inteiro. "
        + "Horas locais no fuso da aplicação, em minuto exato; o fim é exclusivo.")
public record AgendaSemanalRequest(
        @Schema(description = "Períodos de atendimento; um dia pode ter vários (ex.: manhã e tarde). "
                + "Lista vazia: o médico não atende em nenhum dia.")
        @NotNull @Size(max = 70) List<@NotNull @Valid Periodo> horarios,
        @Schema(description = "Intervalos de almoço e descanso, sempre dentro de um período de atendimento do dia")
        @NotNull @Size(max = 70) List<@NotNull @Valid Intervalo> intervalos
) {

    public record Periodo(
            @Schema(example = "SEGUNDA") @NotNull DiaDaSemana diaSemana,
            @Schema(type = "string", example = "08:00") @NotNull LocalTime inicio,
            @Schema(type = "string", example = "18:00") @NotNull LocalTime fim
    ) {
    }

    public record Intervalo(
            @Schema(example = "SEGUNDA") @NotNull DiaDaSemana diaSemana,
            @Schema(example = "ALMOCO") @NotNull TipoIntervalo tipo,
            @Schema(type = "string", example = "12:00") @NotNull LocalTime inicio,
            @Schema(type = "string", example = "13:00") @NotNull LocalTime fim
    ) {
    }
}
