package com.exemplo.agendamento.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.DayOfWeek;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class DiaDaSemanaTest {

    @Test
    void converteDeDayOfWeek() {
        assertThat(DiaDaSemana.de(DayOfWeek.MONDAY)).isEqualTo(DiaDaSemana.SEGUNDA);
        assertThat(DiaDaSemana.de(DayOfWeek.TUESDAY)).isEqualTo(DiaDaSemana.TERCA);
        assertThat(DiaDaSemana.de(DayOfWeek.WEDNESDAY)).isEqualTo(DiaDaSemana.QUARTA);
        assertThat(DiaDaSemana.de(DayOfWeek.THURSDAY)).isEqualTo(DiaDaSemana.QUINTA);
        assertThat(DiaDaSemana.de(DayOfWeek.FRIDAY)).isEqualTo(DiaDaSemana.SEXTA);
        assertThat(DiaDaSemana.de(DayOfWeek.SATURDAY)).isEqualTo(DiaDaSemana.SABADO);
        assertThat(DiaDaSemana.de(DayOfWeek.SUNDAY)).isEqualTo(DiaDaSemana.DOMINGO);
    }

    @ParameterizedTest
    @EnumSource(DiaDaSemana.class)
    void comoDayOfWeekEhOInversoDeDe(DiaDaSemana dia) {
        assertThat(DiaDaSemana.de(dia.comoDayOfWeek())).isEqualTo(dia);
    }

    @ParameterizedTest
    @EnumSource(DayOfWeek.class)
    void deEhOInversoDeComoDayOfWeek(DayOfWeek dia) {
        assertThat(DiaDaSemana.de(dia).comoDayOfWeek()).isEqualTo(dia);
    }

    @Test
    void dataConhecidaCaiNoDiaCerto() {
        // 14/01/2030 é uma segunda-feira
        assertThat(DiaDaSemana.de(LocalDate.of(2030, 1, 14).getDayOfWeek())).isEqualTo(DiaDaSemana.SEGUNDA);
        assertThat(DiaDaSemana.DOMINGO.comoDayOfWeek()).isEqualTo(DayOfWeek.SUNDAY);
    }
}
