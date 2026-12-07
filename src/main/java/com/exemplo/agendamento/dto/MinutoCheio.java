package com.exemplo.agendamento.dto;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * O horário precisa estar num minuto exato: segundos ou frações de segundo são rejeitados (HTTP 400)
 * em vez de truncados, para a consulta nunca ficar num horário diferente do que o cliente enviou.
 * Nulo é aceito (use {@code @NotNull} junto).
 */
@Documented
@Constraint(validatedBy = MinutoCheioValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface MinutoCheio {

    String message() default "deve estar em minuto exato, sem segundos ou frações de segundo";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
