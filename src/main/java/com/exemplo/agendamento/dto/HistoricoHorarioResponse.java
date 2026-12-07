package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.HistoricoHorarioConsulta;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;

public record HistoricoHorarioResponse(
        Long id,
        OffsetDateTime inicioAnterior,
        OffsetDateTime fimAnterior,
        OffsetDateTime inicioNovo,
        OffsetDateTime fimNovo,
        String motivo,
        OffsetDateTime reagendadaEm,
        ResponsavelResponse reagendadaPor
) {

    public static HistoricoHorarioResponse de(HistoricoHorarioConsulta h, ZoneId zona) {
        return new HistoricoHorarioResponse(
                h.getId(),
                emZona(h.getInicioAnterior(), zona),
                emZona(h.getFimAnterior(), zona),
                emZona(h.getInicioNovo(), zona),
                emZona(h.getFimNovo(), zona),
                h.getMotivo(),
                emZona(h.getReagendadaEm(), zona),
                ResponsavelResponse.de(h.getReagendadaPorId(), h.getReagendadaPorPapel()));
    }

    private static OffsetDateTime emZona(Instant instante, ZoneId zona) {
        return instante.atZone(zona).toOffsetDateTime();
    }
}
