package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.SinaisVitais;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;

/** Unidades: pressão em mmHg, frequência em bpm, temperatura em °C, peso em kg, altura em cm. */
public record SinaisVitaisRequest(
        @Positive @Max(999) Integer pressaoSistolica,
        @Positive @Max(999) Integer pressaoDiastolica,
        @Positive @Max(999) Integer frequenciaCardiaca,
        @Positive @Digits(integer = 3, fraction = 2) BigDecimal temperatura,
        @Positive @Digits(integer = 3, fraction = 2) BigDecimal peso,
        @Positive @Digits(integer = 3, fraction = 2) BigDecimal altura
) {
    @AssertTrue(message = "informe ambos os componentes da pressão arterial ou nenhum")
    public boolean isPressaoCompleta() {
        return (pressaoSistolica == null) == (pressaoDiastolica == null);
    }

    public SinaisVitais paraDominio() {
        return new SinaisVitais(pressaoSistolica, pressaoDiastolica, frequenciaCardiaca, temperatura, peso, altura);
    }
}
