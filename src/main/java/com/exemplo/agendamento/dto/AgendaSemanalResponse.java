package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.DiaDaSemana;
import com.exemplo.agendamento.domain.HorarioAtendimento;
import com.exemplo.agendamento.domain.IntervaloAtendimento;
import com.exemplo.agendamento.domain.TipoIntervalo;
import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;

public record AgendaSemanalResponse(
        Long medicoId,
        @Schema(description = "Falso enquanto a agenda nunca foi definida: o médico atende sem restrição de horário")
        boolean agendaConfigurada,
        @Schema(description = "Fuso das horas da agenda", example = "America/Sao_Paulo")
        String fusoHorario,
        List<Periodo> horarios,
        List<Intervalo> intervalos,
        @Schema(description = "Consultas futuras já agendadas que ficaram fora da disponibilidade. "
                + "Continuam válidas; cabe à equipe remarcar ou cancelar.")
        List<Long> consultasForaDaDisponibilidade
) {

    public record Periodo(DiaDaSemana diaSemana,
                          @Schema(type = "string", example = "08:00") @JsonFormat(pattern = "HH:mm") LocalTime inicio,
                          @Schema(type = "string", example = "18:00") @JsonFormat(pattern = "HH:mm") LocalTime fim) {
    }

    public record Intervalo(DiaDaSemana diaSemana, TipoIntervalo tipo,
                            @Schema(type = "string", example = "12:00") @JsonFormat(pattern = "HH:mm") LocalTime inicio,
                            @Schema(type = "string", example = "13:00") @JsonFormat(pattern = "HH:mm") LocalTime fim) {
    }

    public static AgendaSemanalResponse de(Long medicoId, boolean agendaConfigurada, String fusoHorario,
                                           List<HorarioAtendimento> horarios, List<IntervaloAtendimento> intervalos,
                                           List<Long> consultasForaDaDisponibilidade) {
        return new AgendaSemanalResponse(medicoId, agendaConfigurada, fusoHorario,
                horarios.stream()
                        .sorted(Comparator.comparing(HorarioAtendimento::getDiaSemana)
                                .thenComparing(HorarioAtendimento::getInicio))
                        .map(h -> new Periodo(h.getDiaSemana(), h.getInicio(), h.getFim()))
                        .toList(),
                intervalos.stream()
                        .sorted(Comparator.comparing(IntervaloAtendimento::getDiaSemana)
                                .thenComparing(IntervaloAtendimento::getInicio))
                        .map(i -> new Intervalo(i.getDiaSemana(), i.getTipo(), i.getInicio(), i.getFim()))
                        .toList(),
                consultasForaDaDisponibilidade);
    }
}
