package com.exemplo.agendamento.security;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Limite de tentativas de login. Com {@code maxFalhasPorEmail} falhas para o mesmo e-mail (ou
 * {@code maxFalhasPorIp} do mesmo IP) dentro de {@code janela}, novas tentativas recebem 429 até passar
 * {@code bloqueio}. Zero desliga o respectivo limite.
 */
@Validated
@ConfigurationProperties("app.seguranca.login")
public record LoginProperties(
        @PositiveOrZero int maxFalhasPorEmail,
        @PositiveOrZero int maxFalhasPorIp,
        @NotNull Duration janela,
        @NotNull Duration bloqueio
) {
}
