package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.Atendimento;
import com.exemplo.agendamento.domain.Consulta;
import com.exemplo.agendamento.domain.StatusAtendimento;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;

public record AtendimentoResponse(
        Long id,
        Long consultaId,
        ConsultaResponse.Resumo paciente,
        ConsultaResponse.Resumo medico,
        OffsetDateTime inicioConsulta,
        OffsetDateTime fimConsulta,
        StatusAtendimento status,
        OffsetDateTime checkinEm,
        ResponsavelResponse checkinPor,
        OffsetDateTime chamadoEm,
        OffsetDateTime iniciadoEm,
        OffsetDateTime encerradoEm,
        String motivoCancelamento,
        @Schema(description = "Minutos do check-in ao início do atendimento (na fila: até agora; cancelado ou ausente: "
                + "até o encerramento). Nulo enquanto AGENDADO.")
        Long tempoEsperaMinutos,
        @Schema(description = "Minutos do início ao término do atendimento (em andamento: até agora). "
                + "Nulo se o atendimento não começou.")
        Long duracaoMinutos
) {

    /** {@code agora} fecha a espera de quem ainda está na fila e a duração do atendimento em andamento. */
    public static AtendimentoResponse de(Atendimento a, ZoneId zona, Instant agora) {
        Consulta c = a.getConsulta();
        return new AtendimentoResponse(
                a.getId(),
                c.getId(),
                new ConsultaResponse.Resumo(c.getPaciente().getId(), c.getPaciente().getNome()),
                new ConsultaResponse.Resumo(c.getMedico().getId(), c.getMedico().getNome()),
                emZona(c.getInicio(), zona),
                emZona(c.getFim(), zona),
                a.getStatus(),
                emZona(a.getCheckinEm(), zona),
                ResponsavelResponse.de(a.getCheckinPorId(), a.getCheckinPorPapel()),
                emZona(a.getChamadoEm(), zona),
                emZona(a.getIniciadoEm(), zona),
                emZona(a.getEncerradoEm(), zona),
                a.getMotivoCancelamento(),
                emMinutos(a.tempoDeEspera(agora)),
                emMinutos(a.duracao(agora)));
    }

    /** Consulta agendada do dia ainda sem check-in (status AGENDADO, sem atendimento). */
    public static AtendimentoResponse agendado(Consulta c, ZoneId zona) {
        return new AtendimentoResponse(
                null,
                c.getId(),
                new ConsultaResponse.Resumo(c.getPaciente().getId(), c.getPaciente().getNome()),
                new ConsultaResponse.Resumo(c.getMedico().getId(), c.getMedico().getNome()),
                emZona(c.getInicio(), zona),
                emZona(c.getFim(), zona),
                StatusAtendimento.AGENDADO,
                null, null, null, null, null, null, null, null);
    }

    private static Long emMinutos(Duration duracao) {
        return duracao == null ? null : duracao.toMinutes();
    }

    private static OffsetDateTime emZona(Instant instante, ZoneId zona) {
        return instante == null ? null : instante.atZone(zona).toOffsetDateTime();
    }
}
