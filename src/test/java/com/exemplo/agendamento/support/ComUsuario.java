package com.exemplo.agendamento.support;

import com.exemplo.agendamento.domain.Papel;
import org.springframework.security.test.context.support.WithSecurityContext;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Executa o teste autenticado com um {@code UsuarioLogado} fictício, sem emitir JWT (testes {@code @WebMvcTest}).
 * {@code pacienteId}/{@code medicoId} iguais a 0 significam "sem vínculo".
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
@Inherited
@WithSecurityContext(factory = ComUsuarioSecurityContextFactory.class)
public @interface ComUsuario {

    long id() default 900L;

    Papel papel() default Papel.ADMIN;

    long pacienteId() default 0L;

    long medicoId() default 0L;
}
