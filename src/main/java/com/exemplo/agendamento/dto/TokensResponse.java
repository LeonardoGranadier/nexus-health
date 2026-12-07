package com.exemplo.agendamento.dto;

import java.time.Duration;

/** Par de tokens devolvido no login e na renovação. O refresh token antigo deixa de valer a cada renovação. */
public record TokensResponse(
        String tipo,
        String accessToken,
        long expiraEmSegundos,
        String refreshToken,
        long refreshExpiraEmSegundos
) {

    public static TokensResponse de(String accessToken, Duration validadeAccess, String refreshToken,
                                    Duration validadeRefresh) {
        return new TokensResponse("Bearer", accessToken, validadeAccess.toSeconds(), refreshToken,
                validadeRefresh.toSeconds());
    }

    @Override
    public String toString() {
        return "TokensResponse[tipo=" + tipo + ", accessToken=***, refreshToken=***]";
    }
}
