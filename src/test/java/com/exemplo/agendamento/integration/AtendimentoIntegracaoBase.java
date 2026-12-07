package com.exemplo.agendamento.integration;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Base dos testes da fila. O check-in só é aceito perto do horário da consulta, e a API não agenda no passado nem
 * deixa o teste controlar o relógio: as consultas são agendadas em datas futuras fixas e, só durante o check-in,
 * o horário é levado para daqui a 10 minutos e depois devolvido. Assim a fila é consultada sempre numa data
 * conhecida, sem depender da hora em que a suíte roda.
 */
abstract class AtendimentoIntegracaoBase extends IntegracaoBase {

    @Autowired
    protected JdbcTemplate jdbc;

    /** Faz o check-in com {@code cliente} como se a consulta começasse daqui a 10 minutos. */
    protected ResultActions checkin(MockMvc cliente, long consultaId) throws Exception {
        return comConsultaPertoDeAgora(consultaId,
                () -> cliente.perform(post("/api/consultas/{id}/check-in", consultaId)));
    }

    protected ResultActions checkin(long consultaId) throws Exception {
        return checkin(mockMvc, consultaId);
    }

    protected <T> T comConsultaPertoDeAgora(long consultaId, Acao<T> acao) throws Exception {
        Timestamp original = jdbc.queryForObject("select inicio from consultas where id = ?", Timestamp.class,
                consultaId);
        moverConsulta(consultaId, Timestamp.from(Instant.now().plus(10, ChronoUnit.MINUTES)));
        try {
            return acao.executar();
        } finally {
            moverConsulta(consultaId, original);
        }
    }

    private void moverConsulta(long consultaId, Timestamp inicio) {
        jdbc.update("update consultas set inicio = ?, fim = ?::timestamptz + interval '30 minutes' where id = ?",
                inicio, inicio, consultaId);
    }

    protected ResultActions acao(MockMvc cliente, long atendimentoId, String acao) throws Exception {
        return cliente.perform(post("/api/atendimentos/{id}/{acao}", atendimentoId, acao));
    }

    protected ResultActions acao(long atendimentoId, String acao) throws Exception {
        return acao(mockMvc, atendimentoId, acao);
    }

    @FunctionalInterface
    protected interface Acao<T> {
        T executar() throws Exception;
    }
}
