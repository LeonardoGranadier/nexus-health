package com.exemplo.agendamento.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lock consultivo do PostgreSQL (liberado no fim da transação) que separa o cadastro de feriados dos agendamentos.
 * <p>
 * Feriado vale para todos os médicos, então não há linha de médico para travar. Agendamentos e reagendamentos de
 * médicos com agenda configurada pegam o lock compartilhado; o cadastro de feriado pega o exclusivo. O agendamento
 * termina antes (e a consulta aparece em {@code consultasAfetadas} do feriado) ou espera e enxerga o feriado.
 * A espera respeita o {@code lock_timeout} da conexão (estourou → 409).
 */
@Component
public class TravaDosFeriados {

    /** Identificador arbitrário e fixo do lock consultivo (diferente do de documentos legais). */
    static final long CHAVE = 7_007_002L;

    private final JdbcTemplate jdbc;

    public TravaDosFeriados(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void compartilhada() {
        jdbc.query("select pg_advisory_xact_lock_shared(?)", rs -> null, CHAVE);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void exclusiva() {
        jdbc.query("select pg_advisory_xact_lock(?)", rs -> null, CHAVE);
    }
}
