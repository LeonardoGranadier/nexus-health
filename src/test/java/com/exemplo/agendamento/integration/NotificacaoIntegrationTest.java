package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.service.EntregaNotificacaoInterna;
import com.exemplo.agendamento.service.NotificacaoProcessador;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.test.web.servlet.MockMvc;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class NotificacaoIntegrationTest extends AtendimentoIntegracaoBase {
    @Autowired private NotificacaoProcessador processador;
    @Autowired private PlatformTransactionManager manager;
    @Autowired private Clock clock;

    private long consulta(long paciente, long medico, OffsetDateTime inicio) throws Exception {
        return idDe(agendar(paciente, medico, inicio).andExpect(status().isCreated()));
    }

    private Long evento(long consulta, String tipo) {
        return jdbc.queryForObject("""
                select id from notificacao_outbox where consulta_id = ? and tipo = ? order by id desc limit 1
                """, Long.class, consulta, tipo);
    }

    private void tornarPrioritario(long id) {
        // Apenas a fixture: escolhe o evento de interesse em um banco de integração compartilhado.
        jdbc.update("update notificacao_outbox set disponivel_em = '1900-01-01T00:00:00Z' where id = ?", id);
    }

    @Test
    void agendamentoEntregaInternaELeituraIdempotenteIsoladaPorPaciente() throws Exception {
        long paciente = criarPaciente();
        long consulta = consulta(paciente, criarMedico(), daquiADias(120, 9, 0));
        assertThat(jdbc.queryForObject("select count(*) from notificacao_outbox where consulta_id = ?",
                Integer.class, consulta)).isEqualTo(3);
        Long id = evento(consulta, "AGENDADA");
        tornarPrioritario(id);
        assertThat(processador.processarUm()).isTrue();
        MockMvc proprio = autenticadoComo(Papel.PACIENTE, paciente, null);
        proprio.perform(get("/api/notificacoes").param("somenteNaoLidas", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.conteudo[0].id").value(id))
                .andExpect(jsonPath("$.conteudo[0].tipo").value("AGENDADA"));
        var outro = autenticadoComo(Papel.PACIENTE, criarPaciente(), null);
        outro.perform(patch("/api/notificacoes/{id}/lida", id)).andExpect(status().isNotFound());
        proprio.perform(patch("/api/notificacoes/{id}/lida", id)).andExpect(status().isNoContent());
        var data = jdbc.queryForObject("select lida_em from notificacoes where id = ?", java.sql.Timestamp.class, id);
        proprio.perform(patch("/api/notificacoes/{id}/lida", id)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select lida_em from notificacoes where id = ?", java.sql.Timestamp.class, id))
                .isEqualTo(data);
        proprio.perform(get("/api/notificacoes").param("somenteNaoLidas", "true"))
                .andExpect(jsonPath("$.totalElementos").value(0));
        mockMvc.perform(get("/api/notificacoes")).andExpect(status().isForbidden());
        proprio.perform(get("/api/notificacoes/envios")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/notificacoes/envios").param("estado", "ENVIADA"))
                .andExpect(status().isOk());
    }

    @Test
    void reagendamentoDescartaLembretesAntigosECancelamentoDescartaNovos() throws Exception {
        long consulta = consulta(criarPaciente(), criarMedico(), daquiADias(121, 9, 0));
        long antigo = evento(consulta, "LEMBRETE_24H");
        postJson("/api/consultas/" + consulta + "/reagendamento",
                "{\"novoInicio\":\"" + daquiADias(122, 9, 0) + "\"}").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select estado from notificacao_outbox where id = ?", String.class, antigo))
                .isEqualTo("DESCARTADA");
        long novo = evento(consulta, "LEMBRETE_24H");
        assertThat(novo).isNotEqualTo(antigo);
        postJson("/api/consultas/" + consulta + "/cancelamento", "{\"motivo\":\"Teste fictício\"}")
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("""
                select count(*) from notificacao_outbox where consulta_id = ?
                and tipo like 'LEMBRETE%' and estado = 'PENDENTE'""", Integer.class, consulta)).isZero();
        assertThat(evento(consulta, "CANCELADA")).isNotNull();
    }

    @Test
    void falhaReverteEntregaEAgendaRetentativaAteEntregaBemSucedida() throws Exception {
        long consulta = consulta(criarPaciente(), criarMedico(), daquiADias(123, 9, 0));
        long id = evento(consulta, "AGENDADA");
        tornarPrioritario(id);
        var falha = new EntregaNotificacaoInterna(jdbc) {
            @Override public void entregar(long eventoId, Instant agora) {
                super.entregar(eventoId, agora);
                throw new IllegalStateException("Falha fictícia de entrega");
            }
        };
        var worker = new NotificacaoProcessador(jdbc, falha, manager, clock);
        assertThat(worker.processarUm()).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from notificacoes where id = ?", Integer.class, id)).isZero();
        assertThat(jdbc.queryForObject("select tentativas from notificacao_outbox where id = ?", Integer.class, id))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select estado from notificacao_outbox where id = ?", String.class, id))
                .isEqualTo("PENDENTE");
        tornarPrioritario(id);
        assertThat(processador.processarUm()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from notificacoes where id = ?", Integer.class, id)).isEqualTo(1);
    }

    @Test
    void chamadaDaFilaGeraNotificacaoECancelamentoOperacionalCancelaLembretes() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        long consulta = consulta(paciente, medico, daquiADias(124, 9, 0));
        long atendimento = idDe(checkin(consulta).andExpect(status().isCreated()));
        acao(atendimento, "chamar").andExpect(status().isOk());
        long id = evento(consulta, "PACIENTE_CHAMADO");
        tornarPrioritario(id);
        assertThat(processador.processarUm()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from notificacoes where id = ?", Integer.class, id)).isEqualTo(1);
        postJson("/api/atendimentos/" + atendimento + "/cancelar", "{\"motivo\":\"Teste fictício\"}")
                .andExpect(status().isOk());
        assertThat(evento(consulta, "CANCELADA")).isNotNull();
        assertThat(jdbc.queryForObject("""
                select count(*) from notificacao_outbox where consulta_id = ?
                and tipo like 'LEMBRETE%' and estado = 'PENDENTE'""", Integer.class, consulta)).isZero();
    }

    @Test
    void lembretesProgramadosComAntecedenciaEEntregaSemDuplicidade() throws Exception {
        var inicio = daquiADias(125, 9, 0);
        long consulta = consulta(criarPaciente(), criarMedico(), inicio);
        long id = evento(consulta, "LEMBRETE_24H");
        assertThat(jdbc.queryForObject("select disponivel_em from notificacao_outbox where id = ?",
                java.sql.Timestamp.class, id).toInstant()).isEqualTo(inicio.minusHours(24).toInstant());
        long segundo = evento(consulta, "LEMBRETE_2H");
        assertThat(jdbc.queryForObject("select disponivel_em from notificacao_outbox where id = ?",
                java.sql.Timestamp.class, segundo).toInstant()).isEqualTo(inicio.minusHours(2).toInstant());
        tornarPrioritario(id);
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var a = executor.submit((java.util.concurrent.Callable<Boolean>) processador::processarUm);
            var b = executor.submit((java.util.concurrent.Callable<Boolean>) processador::processarUm);
            a.get();
            b.get();
        }
        assertThat(jdbc.queryForObject("select count(*) from notificacoes where id = ?", Integer.class, id)).isEqualTo(1);
    }

    @Test
    void cincoFalhasEncerramTentativasSemGerarMensagem() throws Exception {
        long consulta = consulta(criarPaciente(), criarMedico(), daquiADias(126, 9, 0));
        long id = evento(consulta, "AGENDADA");
        var falha = new EntregaNotificacaoInterna(jdbc) {
            @Override public void entregar(long eventoId, Instant agora) {
                throw new IllegalStateException("Falha fictícia");
            }
        };
        var worker = new NotificacaoProcessador(jdbc, falha, manager, clock);
        for (int i = 0; i < 5; i++) {
            tornarPrioritario(id);
            assertThat(worker.processarUm()).isFalse();
        }
        assertThat(jdbc.queryForObject("select estado from notificacao_outbox where id = ?", String.class, id))
                .isEqualTo("FALHA");
        assertThat(jdbc.queryForObject("select tentativas from notificacao_outbox where id = ?", Integer.class, id))
                .isEqualTo(5);
        assertThat(jdbc.queryForObject("select count(*) from notificacoes where id = ?", Integer.class, id)).isZero();
    }
}
