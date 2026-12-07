package com.exemplo.agendamento.exception;

import java.time.Duration;

/** Muitas tentativas de login falhas: novas tentativas são recusadas (429) até o fim do bloqueio. */
public class LoginBloqueadoException extends RuntimeException {

    private final Duration tempoRestante;

    public LoginBloqueadoException(Duration tempoRestante) {
        super("Muitas tentativas de login. Tente novamente mais tarde.");
        this.tempoRestante = tempoRestante;
    }

    /** Arredondado para cima, em segundos (no mínimo 1): valor do cabeçalho {@code Retry-After}. */
    public long getSegundosRestantes() {
        long segundos = tempoRestante.toSeconds() + (tempoRestante.toNanosPart() > 0 ? 1 : 0);
        return Math.max(1, segundos);
    }
}
