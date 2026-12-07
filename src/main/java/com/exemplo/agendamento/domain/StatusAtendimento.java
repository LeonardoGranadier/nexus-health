package com.exemplo.agendamento.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Etapas do atendimento no dia da consulta.
 * <pre>
 * AGENDADO → AGUARDANDO → CHAMADO → EM_ATENDIMENTO → FINALIZADO
 *                │           ├────→ NAO_COMPARECEU
 *                └───────────┴────→ CANCELADO
 * </pre>
 * AGENDADO é a consulta agendada ainda sem check-in: não tem registro em {@code atendimentos} (é derivado da
 * consulta) e só aparece na fila e como status anterior do check-in no histórico.
 */
public enum StatusAtendimento {
    AGENDADO,
    AGUARDANDO,
    CHAMADO,
    EM_ATENDIMENTO,
    FINALIZADO,
    NAO_COMPARECEU,
    CANCELADO;

    /** Status que ainda aparecem na fila do dia. */
    public static final Set<StatusAtendimento> ATIVOS = EnumSet.of(AGUARDANDO, CHAMADO, EM_ATENDIMENTO);

    /** Status finais: o atendimento não muda mais. */
    public static final Set<StatusAtendimento> ENCERRADOS = EnumSet.of(FINALIZADO, NAO_COMPARECEU, CANCELADO);

    public boolean podeIrPara(StatusAtendimento destino) {
        return switch (this) {
            case AGENDADO -> destino == AGUARDANDO;
            case AGUARDANDO -> destino == CHAMADO || destino == CANCELADO;
            case CHAMADO -> destino == EM_ATENDIMENTO || destino == NAO_COMPARECEU || destino == CANCELADO;
            case EM_ATENDIMENTO -> destino == FINALIZADO;
            case FINALIZADO, NAO_COMPARECEU, CANCELADO -> false;
        };
    }

    public boolean isEncerrado() {
        return ENCERRADOS.contains(this);
    }
}
