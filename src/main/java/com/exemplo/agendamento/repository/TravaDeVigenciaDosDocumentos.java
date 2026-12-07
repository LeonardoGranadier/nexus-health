package com.exemplo.agendamento.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lock consultivo do PostgreSQL (liberado no fim da transação) que separa a ativação de documentos legais
 * das operações que dependem da versão vigente.
 * <p>
 * Agendamentos e aceites pegam o lock compartilhado (não disputam entre si); a ativação pega o exclusivo.
 * Assim uma versão nunca entra em vigor no meio de um agendamento: ele termina antes, com a versão anterior,
 * ou espera e enxerga a nova. A espera respeita o {@code lock_timeout} da conexão (estourou → 409).
 */
@Component
public class TravaDeVigenciaDosDocumentos {

    /** Identificador arbitrário e fixo do lock consultivo. */
    static final long CHAVE = 7_007_001L;

    private final JdbcTemplate jdbc;

    public TravaDeVigenciaDosDocumentos(JdbcTemplate jdbc) {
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
