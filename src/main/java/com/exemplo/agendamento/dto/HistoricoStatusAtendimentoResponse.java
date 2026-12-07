package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.HistoricoStatusAtendimento;
import com.exemplo.agendamento.domain.StatusAtendimento;

import java.time.OffsetDateTime;
import java.time.ZoneId;

public record HistoricoStatusAtendimentoResponse(
        Long id,
        StatusAtendimento statusAnterior,
        StatusAtendimento statusNovo,
        String motivo,
        OffsetDateTime alteradoEm,
        ResponsavelResponse alteradoPor
) {

    public static HistoricoStatusAtendimentoResponse de(HistoricoStatusAtendimento h, ZoneId zona) {
        return new HistoricoStatusAtendimentoResponse(
                h.getId(),
                h.getStatusAnterior(),
                h.getStatusNovo(),
                h.getMotivo(),
                h.getAlteradoEm().atZone(zona).toOffsetDateTime(),
                ResponsavelResponse.de(h.getAlteradoPorId(), h.getAlteradoPorPapel()));
    }
}
