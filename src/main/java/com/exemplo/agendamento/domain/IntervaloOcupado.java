package com.exemplo.agendamento.domain;

import java.time.Instant;

/** Horário já tomado por uma consulta agendada: [inicio, fim). */
public record IntervaloOcupado(Long consultaId, Instant inicio, Instant fim) {

    public boolean cruza(Instant outroInicio, Instant outroFim) {
        return inicio.isBefore(outroFim) && fim.isAfter(outroInicio);
    }
}
