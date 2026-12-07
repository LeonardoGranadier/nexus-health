package com.exemplo.agendamento.service;

import com.exemplo.agendamento.exception.RegraDeNegocioException;
import java.time.Instant;
import java.time.ZoneId;

final class GradeDeHorarios {
    private GradeDeHorarios() {}

    static void exigir(Instant inicio, ZoneId zona) {
        var local = inicio.atZone(zona).toLocalTime();
        if (local.getMinute() % 30 != 0 || local.getSecond() != 0 || local.getNano() != 0) {
            throw new RegraDeNegocioException("O início da consulta deve respeitar a grade de 30 minutos");
        }
    }
}
