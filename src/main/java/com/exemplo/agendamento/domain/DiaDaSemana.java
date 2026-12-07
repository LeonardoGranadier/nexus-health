package com.exemplo.agendamento.domain;

import java.time.DayOfWeek;

/** Dia da semana da agenda de atendimento (mesma ordem do ISO-8601: segunda = 1). */
public enum DiaDaSemana {
    SEGUNDA,
    TERCA,
    QUARTA,
    QUINTA,
    SEXTA,
    SABADO,
    DOMINGO;

    public static DiaDaSemana de(DayOfWeek dia) {
        return values()[dia.getValue() - 1];
    }

    public DayOfWeek comoDayOfWeek() {
        return DayOfWeek.of(ordinal() + 1);
    }
}
