package com.exemplo.agendamento.domain;

/** Pausa recorrente dentro do horário de atendimento. */
public enum TipoIntervalo {
    ALMOCO("intervalo de almoço"),
    DESCANSO("intervalo de descanso");

    private final String descricao;

    TipoIntervalo(String descricao) {
        this.descricao = descricao;
    }

    public String descricao() {
        return descricao;
    }
}
