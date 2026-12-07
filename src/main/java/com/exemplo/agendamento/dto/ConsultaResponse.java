package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.Consulta;
import com.exemplo.agendamento.domain.StatusConsulta;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;

public record ConsultaResponse(
        Long id,
        Resumo paciente,
        Resumo medico,
        OffsetDateTime inicio,
        OffsetDateTime fim,
        StatusConsulta status,
        String motivoCancelamento,
        OffsetDateTime canceladaEm,
        ResponsavelResponse canceladaPor
) {

    public record Resumo(Long id, String nome) {
    }

    public static ConsultaResponse de(Consulta c, ZoneId zona) {
        return new ConsultaResponse(
                c.getId(),
                new Resumo(c.getPaciente().getId(), c.getPaciente().getNome()),
                new Resumo(c.getMedico().getId(), c.getMedico().getNome()),
                emZona(c.getInicio(), zona),
                emZona(c.getFim(), zona),
                c.getStatus(),
                c.getMotivoCancelamento(),
                emZona(c.getCanceladaEm(), zona),
                ResponsavelResponse.de(c.getCanceladaPorId(), c.getCanceladaPorPapel()));
    }

    private static OffsetDateTime emZona(Instant instante, ZoneId zona) {
        return instante == null ? null : instante.atZone(zona).toOffsetDateTime();
    }
}
