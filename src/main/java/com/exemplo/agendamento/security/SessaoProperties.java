package com.exemplo.agendamento.security;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Prazo absoluto da sessão, contado do login ({@code APP_SESSAO_DURACAO_MAXIMA}). Renovar o refresh token não
 * estende a sessão além dele.
 */
@Validated
@ConfigurationProperties("app.seguranca.sessao")
public record SessaoProperties(@NotNull Duration duracaoMaxima) {

    public SessaoProperties {
        if (duracaoMaxima != null && (duracaoMaxima.isNegative() || duracaoMaxima.isZero())) {
            throw new IllegalArgumentException("app.seguranca.sessao.duracao-maxima precisa ser positiva");
        }
    }
}
