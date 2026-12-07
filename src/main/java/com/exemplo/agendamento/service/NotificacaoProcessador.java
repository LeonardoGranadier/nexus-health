package com.exemplo.agendamento.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class NotificacaoProcessador {
    private static final Logger log = LoggerFactory.getLogger(NotificacaoProcessador.class);
    private final JdbcTemplate jdbc;
    private final EntregaNotificacaoInterna entrega;
    private final TransactionTemplate transacao;
    private final Clock clock;

    private record Evento(long id, long consulta, String tipo, Instant inicio, int tentativas) {}

    public NotificacaoProcessador(JdbcTemplate jdbc, EntregaNotificacaoInterna entrega,
                                 PlatformTransactionManager manager, Clock clock) {
        this.jdbc = jdbc;
        this.entrega = entrega;
        this.transacao = new TransactionTemplate(manager);
        this.transacao.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    /** Uma transação por evento, ordem de locks consulta -> outbox; vários workers podem executar. */
    public boolean processarUm() {
        AtomicReference<Evento> selecionado = new AtomicReference<>();
        try {
            return Boolean.TRUE.equals(transacao.execute(status -> {
                Instant agora = clock.instant();
                var ids = jdbc.query("""
                        select o.id from notificacao_outbox o join consultas c on c.id = o.consulta_id
                        where o.estado = 'PENDENTE' and o.disponivel_em <= ?
                        order by o.disponivel_em, o.id limit 1 for update of c skip locked
                        """, (rs, n) -> rs.getLong(1), Timestamp.from(agora));
                if (ids.isEmpty()) return false;
                var eventos = jdbc.query("""
                        select id, consulta_id, tipo, inicio_consulta, tentativas from notificacao_outbox
                        where id = ? and estado = 'PENDENTE' and disponivel_em <= ? for update
                        """, (rs, n) -> new Evento(rs.getLong(1), rs.getLong(2), rs.getString(3),
                        rs.getTimestamp(4).toInstant(), rs.getInt(5)), ids.getFirst(), Timestamp.from(agora));
                if (eventos.isEmpty()) return false;
                Evento e = eventos.getFirst();
                selecionado.set(e);
                if (obsoleto(e, agora)) {
                    finalizar(e.id(), "DESCARTADA", agora);
                } else {
                    entrega.entregar(e.id(), agora);
                    finalizar(e.id(), "ENVIADA", agora);
                }
                return true;
            }));
        } catch (RuntimeException ex) {
            Evento e = selecionado.get();
            log.warn("Falha no processamento interno de notificações");
            if (e != null) {
                // A primeira transação já foi revertida. CAS evita sobrescrever outro worker/cancelamento.
                transacao.executeWithoutResult(status -> {
                    Instant agora = clock.instant();
                    int tentativa = e.tentativas() + 1;
                    boolean terminal = tentativa >= 5;
                    jdbc.update("""
                            update notificacao_outbox set tentativas = ?, estado = ?, disponivel_em = ?,
                                processado_em = ?, erro_codigo = 'ENTREGA_INTERNA'
                            where id = ? and estado = 'PENDENTE' and tentativas = ?
                            """, tentativa, terminal ? "FALHA" : "PENDENTE",
                            Timestamp.from(agora.plusSeconds(30L << (tentativa - 1))),
                            terminal ? Timestamp.from(agora) : null, e.id(), e.tentativas());
                });
            }
            return false;
        }
    }

    private boolean obsoleto(Evento e, Instant agora) {
        if (e.tipo().startsWith("LEMBRETE")) {
            if ("LEMBRETE_24H".equals(e.tipo()) && !agora.isBefore(e.inicio().minusSeconds(7200))) {
                return true;
            }
            return !Boolean.TRUE.equals(jdbc.queryForObject("""
                    select exists(select 1 from consultas c where c.id = ? and c.status = 'AGENDADA'
                        and c.inicio = ? and c.inicio > ?
                        and not exists(select 1 from atendimentos a where a.consulta_id = c.id))
                    """, Boolean.class, e.consulta(), Timestamp.from(e.inicio()), Timestamp.from(agora)));
        }
        if ("PACIENTE_CHAMADO".equals(e.tipo())) {
            return !Boolean.TRUE.equals(jdbc.queryForObject("""
                    select exists(select 1 from atendimentos where consulta_id = ? and status = 'CHAMADO')
                    """, Boolean.class, e.consulta()));
        }
        return false;
    }

    private void finalizar(long id, String estado, Instant agora) {
        jdbc.update("update notificacao_outbox set estado = ?, processado_em = ?, erro_codigo = null where id = ?",
                estado, Timestamp.from(agora), id);
    }
}
