package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Consulta;
import com.exemplo.agendamento.domain.TipoNotificacao;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.Duration;

/** Publicação local atômica com a alteração da consulta. Não envia mensagens externas. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class NotificacaoOutboxService {
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public NotificacaoOutboxService(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public void agendada(Consulta consulta) {
        Instant agora = clock.instant();
        inserir(consulta, TipoNotificacao.AGENDADA, agora, agora);
        lembretes(consulta, agora);
    }

    public void reagendada(Consulta consulta) {
        Instant agora = clock.instant();
        descartarLembretes(consulta.getId(), agora);
        inserir(consulta, TipoNotificacao.REAGENDADA, agora, agora);
        lembretes(consulta, agora);
    }

    public void cancelada(Consulta consulta) {
        Instant agora = clock.instant();
        descartarLembretes(consulta.getId(), agora);
        encerrarChamada(consulta.getId());
        inserir(consulta, TipoNotificacao.CANCELADA, agora, agora);
    }

    public void chamado(Consulta consulta) {
        Instant agora = clock.instant();
        inserir(consulta, TipoNotificacao.PACIENTE_CHAMADO, agora, agora);
    }

    public void encerrarChamada(Long consultaId) {
        jdbc.update("""
                update notificacao_outbox set estado = 'DESCARTADA', processado_em = ?
                where consulta_id = ? and estado = 'PENDENTE' and tipo = 'PACIENTE_CHAMADO'
                """, Timestamp.from(clock.instant()), consultaId);
    }

    private void descartarLembretes(Long id, Instant agora) {
        jdbc.update("""
                update notificacao_outbox set estado = 'DESCARTADA', processado_em = ?
                where consulta_id = ? and estado = 'PENDENTE' and tipo in ('LEMBRETE_24H','LEMBRETE_2H')
                """, Timestamp.from(agora), id);
    }

    private void lembretes(Consulta consulta, Instant agora) {
        lembrete(consulta, TipoNotificacao.LEMBRETE_24H, Duration.ofHours(24), agora);
        lembrete(consulta, TipoNotificacao.LEMBRETE_2H, Duration.ofHours(2), agora);
    }

    private void lembrete(Consulta consulta, TipoNotificacao tipo, Duration antecedencia, Instant agora) {
        Instant horario = consulta.getInicio().minus(antecedencia);
        if (!horario.isBefore(agora)) inserir(consulta, tipo, agora, horario);
    }

    private void inserir(Consulta consulta, TipoNotificacao tipo, Instant agora, Instant disponivel) {
        jdbc.update("""
                insert into notificacao_outbox
                (consulta_id,paciente_id,tipo,revisao,inicio_consulta,criado_em,disponivel_em)
                values (?,?,?,?,?,?,?) on conflict (consulta_id,tipo,revisao) do nothing
                """, consulta.getId(), consulta.getPaciente().getId(), tipo.name(), consulta.getVersao(),
                Timestamp.from(consulta.getInicio()), Timestamp.from(agora), Timestamp.from(disponivel));
    }
}
