package com.exemplo.agendamento.dto;

import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class MinutoCheioValidatorTest {

    private final MinutoCheioValidator validador = new MinutoCheioValidator();

    private boolean valido(OffsetDateTime valor) {
        return validador.isValid(valor, null);
    }

    @Test
    void nuloEValido() {
        assertThat(valido(null)).isTrue();
    }

    @Test
    void minutoExatoEValido() {
        assertThat(valido(OffsetDateTime.parse("2030-01-15T14:00:00-03:00"))).isTrue();
    }

    @Test
    void horarioComSegundosEInvalido() {
        assertThat(valido(OffsetDateTime.parse("2030-01-15T14:00:42-03:00"))).isFalse();
    }

    @Test
    void horarioComFracaoDeSegundoEInvalido() {
        assertThat(valido(OffsetDateTime.parse("2030-01-15T14:00:00.5-03:00"))).isFalse();
        assertThat(valido(OffsetDateTime.parse("2030-01-15T14:00:00.000001-03:00"))).isFalse();
    }

    @Test
    void offsetComSegundosEInvalido() {
        ZoneOffset offset = ZoneOffset.ofHoursMinutesSeconds(-3, 0, -30);

        assertThat(valido(OffsetDateTime.of(2030, 1, 15, 14, 0, 0, 0, offset))).isFalse();
    }
}
