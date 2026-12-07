package com.exemplo.agendamento.domain;

/** Indisponibilidade pontual do médico: bloqueio de um período ou férias (dias inteiros). */
public enum TipoBloqueio {
    BLOQUEIO("agenda bloqueada"),
    FERIAS("médico em férias");

    private final String descricao;

    TipoBloqueio(String descricao) {
        this.descricao = descricao;
    }

    public String descricao() {
        return descricao;
    }
}
