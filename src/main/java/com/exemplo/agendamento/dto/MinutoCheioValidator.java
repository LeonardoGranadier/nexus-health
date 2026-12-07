package com.exemplo.agendamento.dto;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.time.Instant;
import java.time.OffsetDateTime;

public class MinutoCheioValidator implements ConstraintValidator<MinutoCheio, OffsetDateTime> {

    @Override
    public boolean isValid(OffsetDateTime valor, ConstraintValidatorContext contexto) {
        if (valor == null) {
            return true;
        }
        // verificado no instante (UTC): um offset com segundos também deslocaria o horário real
        Instant instante = valor.toInstant();
        return instante.getNano() == 0 && instante.getEpochSecond() % 60 == 0;
    }
}
