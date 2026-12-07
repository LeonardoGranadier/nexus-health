package com.exemplo.agendamento.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Configuração dos tokens. O segredo vem só do ambiente ({@code APP_JWT_SECRET}); sem ele, ou com o valor de exemplo,
 * a aplicação não sobe.
 */
@Validated
@ConfigurationProperties("app.seguranca.jwt")
public record JwtProperties(
        @NotBlank String segredo,
        @NotBlank String emissor,
        @NotNull Duration validadeAccessToken,
        @NotNull Duration validadeRefreshToken
) {

    /** HS256 exige chave de pelo menos 256 bits. */
    public static final int TAMANHO_MINIMO_SEGREDO = 32;

    public JwtProperties {
        if (segredo != null && !segredo.isBlank()) {
            if (segredo.getBytes(StandardCharsets.UTF_8).length < TAMANHO_MINIMO_SEGREDO) {
                throw new IllegalArgumentException(
                        "app.seguranca.jwt.segredo (APP_JWT_SECRET) precisa ter pelo menos 32 bytes");
            }
            if (ValoresDeExemplo.segredoFraco(segredo)) {
                throw new IllegalArgumentException("app.seguranca.jwt.segredo (APP_JWT_SECRET) é um valor de exemplo "
                        + "ou previsível; gere um aleatório (ex.: openssl rand -base64 48)");
            }
        }
    }
}
