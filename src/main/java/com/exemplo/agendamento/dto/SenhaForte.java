package com.exemplo.agendamento.dto;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A senha do {@link UsuarioRequest} cumpre a
 * {@link com.exemplo.agendamento.security.PoliticaDeSenha PoliticaDeSenha} (que compara com o e-mail, por isso a
 * validação é na classe). O erro é reportado no campo {@code senha}. Senha nula ou fora do tamanho fica para
 * {@code @NotBlank}/{@code @Size}.
 */
@Documented
@Constraint(validatedBy = SenhaForteValidator.class)
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface SenhaForte {

    String message() default "não cumpre a política de senha";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
