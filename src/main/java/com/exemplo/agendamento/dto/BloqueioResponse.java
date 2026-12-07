package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.BloqueioAgenda;
import com.exemplo.agendamento.domain.TipoBloqueio;

import java.time.OffsetDateTime;
import java.time.ZoneId;

public record BloqueioResponse(
        Long id,
        Long medicoId,
        TipoBloqueio tipo,
        OffsetDateTime inicio,
        OffsetDateTime fim,
        String motivo,
        OffsetDateTime criadoEm,
        ResponsavelResponse criadoPor
) {

    public static BloqueioResponse de(BloqueioAgenda b, ZoneId zona) {
        return new BloqueioResponse(b.getId(), b.getMedicoId(), b.getTipo(),
                b.getInicio().atZone(zona).toOffsetDateTime(),
                b.getFim().atZone(zona).toOffsetDateTime(),
                b.getMotivo(),
                b.getCriadoEm().atZone(zona).toOffsetDateTime(),
                ResponsavelResponse.de(b.getCriadoPorId(), b.getCriadoPorPapel()));
    }
}
