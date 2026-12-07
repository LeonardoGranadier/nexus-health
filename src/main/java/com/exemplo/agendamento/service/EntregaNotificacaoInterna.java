package com.exemplo.agendamento.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.sql.Timestamp;
import java.time.Instant;

/** Canal exclusivamente interno. A inserção participa da mesma transação do estado do outbox. */
@Component
public class EntregaNotificacaoInterna {
    private final JdbcTemplate jdbc;
    public EntregaNotificacaoInterna(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    public void entregar(long eventoId, Instant agora) {
        jdbc.update("insert into notificacoes(id, entregue_em) values (?,?) on conflict (id) do nothing",
                eventoId, Timestamp.from(agora));
    }
}
