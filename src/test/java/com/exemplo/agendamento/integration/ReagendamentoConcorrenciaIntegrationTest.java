package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.support.Disparo;
import com.exemplo.agendamento.support.Disparo.Requisicao;
import com.exemplo.agendamento.support.Disparo.Resposta;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.exemplo.agendamento.support.Disparo.MEDICO_OCUPADO;
import static com.exemplo.agendamento.support.Disparo.afirmarConflitosDeNegocio;
import static com.exemplo.agendamento.support.Disparo.afirmarSemErroDoServidor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Reagendamentos disparados ao mesmo tempo (liberados juntos por um latch): o estado final da consulta
 * e o histórico precisam continuar consistentes.
 */
class ReagendamentoConcorrenciaIntegrationTest extends IntegracaoBase {

    private static final int REQUISICOES = 10;

    @Autowired
    private JdbcTemplate jdbc;

    private ResultActions reagendar(long consultaId, OffsetDateTime novoInicio) throws Exception {
        return postJson("/api/consultas/" + consultaId + "/reagendamento",
                "{\"novoInicio\":\"" + novoInicio + "\"}");
    }

    @RepeatedTest(3)
    void consultasDiferentesDoMesmoMedicoDisputandoOMesmoHorario() throws Exception {
        long medico = criarMedico();
        OffsetDateTime base = daquiADias(40, 7, 0);
        List<Long> consultas = new ArrayList<>();
        for (int i = 0; i < REQUISICOES; i++) {
            consultas.add(idDe(agendar(criarPaciente(), medico, base.plusMinutes(30L * i))));
        }
        OffsetDateTime alvo = daquiADias(41, 15, 0);

        List<Resposta> respostas = disparar(i -> reagendar(consultas.get(i), alvo));
        List<Integer> statusHttp = respostas.stream().map(Resposta::status).toList();

        afirmarSemErroDoServidor(respostas);
        assertThat(statusHttp).containsOnly(200, 409);
        assertThat(statusHttp).filteredOn(s -> s == 200).hasSize(1);
        assertThat(statusHttp).filteredOn(s -> s == 409).hasSize(REQUISICOES - 1);
        afirmarConflitosDeNegocio(respostas, MEDICO_OCUPADO);
        Integer noAlvo = jdbc.queryForObject("""
                select count(*) from consultas
                where medico_id = ? and status = 'AGENDADA' and inicio = ?""",
                Integer.class, medico, Timestamp.from(alvo.toInstant()));
        assertThat(noAlvo).isEqualTo(1);
        Integer historicos = jdbc.queryForObject("""
                select count(*) from consultas_historico_horarios h join consultas c on c.id = h.consulta_id
                where c.medico_id = ?""", Integer.class, medico);
        assertThat(historicos).isEqualTo(1);
    }

    @Test
    void mesmaConsultaReagendadaSimultaneamenteMantemHistoricoEncadeado() throws Exception {
        OffsetDateTime original = daquiADias(42, 7, 0);
        long id = idDe(agendar(criarPaciente(), criarMedico(), original));
        OffsetDateTime base = daquiADias(43, 7, 0);

        List<Resposta> respostas = disparar(i -> reagendar(id, base.plusMinutes(30L * i)));
        List<Integer> statusHttp = respostas.stream().map(Resposta::status).toList();

        // as requisições são serializadas pelo lock: todas válidas, aplicadas uma depois da outra
        afirmarSemErroDoServidor(respostas);
        assertThat(statusHttp).containsOnly(200);
        List<Map<String, Object>> historico = jdbc.queryForList("""
                select inicio_anterior, inicio_novo from consultas_historico_horarios
                where consulta_id = ? order by id""", id);
        assertThat(historico).hasSize(REQUISICOES);
        assertThat(instante(historico.getFirst().get("inicio_anterior"))).isEqualTo(original.toInstant());
        for (int i = 1; i < historico.size(); i++) {
            assertThat(historico.get(i).get("inicio_anterior")).isEqualTo(historico.get(i - 1).get("inicio_novo"));
        }
        Timestamp inicioAtual = jdbc.queryForObject("select inicio from consultas where id = ?", Timestamp.class, id);
        assertThat(inicioAtual).isEqualTo(historico.getLast().get("inicio_novo"));

        // Regressão: a API ordena por reagendada_em (depois id). Como o relógio é lido depois dos locks,
        // essa ordem é a de aplicação real e o encadeamento também vale pelo endpoint de histórico.
        String corpo = mockMvc.perform(get("/api/consultas/{id}/historico-horarios", id))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<Instant> anteriores = instantes(JsonPath.read(corpo, "$[*].inicioAnterior"));
        List<Instant> novos = instantes(JsonPath.read(corpo, "$[*].inicioNovo"));
        assertThat(anteriores).hasSize(REQUISICOES);
        assertThat(novos).hasSize(REQUISICOES);
        assertThat(anteriores.getFirst()).isEqualTo(original.toInstant());
        for (int i = 1; i < anteriores.size(); i++) {
            assertThat(anteriores.get(i)).as("inicioAnterior do item %d", i).isEqualTo(novos.get(i - 1));
        }
        assertThat(novos.getLast()).isEqualTo(inicioAtual.toInstant());
    }

    @RepeatedTest(3)
    void reagendamentoECancelamentoSimultaneosNaoDeixamEstadoInconsistente() throws Exception {
        OffsetDateTime original = daquiADias(44, 9, 0);
        long id = idDe(agendar(criarPaciente(), criarMedico(), original));
        OffsetDateTime novo = daquiADias(45, 9, 0);

        List<Resposta> respostas = Disparo.disparar(2, i -> i == 0
                ? reagendar(id, novo)
                : postJson("/api/consultas/" + id + "/cancelamento", "{\"motivo\":\"Desistência\"}"));
        List<Integer> statusHttp = respostas.stream().map(Resposta::status).toList();

        afirmarSemErroDoServidor(respostas);
        int statusReagendamento = statusHttp.get(0);
        assertThat(statusHttp.get(1)).isEqualTo(200);
        assertThat(statusReagendamento).isIn(200, 422);
        Integer historicos = jdbc.queryForObject(
                "select count(*) from consultas_historico_horarios where consulta_id = ?", Integer.class, id);
        Timestamp inicio = jdbc.queryForObject("select inicio from consultas where id = ?", Timestamp.class, id);
        if (statusReagendamento == 200) {
            assertThat(historicos).isEqualTo(1);
            assertThat(inicio.toInstant()).isEqualTo(novo.toInstant());
        } else {
            assertThat(respostas.get(0).detail()).isEqualTo("Não é permitido reagendar uma consulta cancelada");
            assertThat(historicos).isZero();
            assertThat(inicio.toInstant()).isEqualTo(original.toInstant());
        }
    }

    private static Instant instante(Object valor) {
        return ((Timestamp) valor).toInstant();
    }

    private static List<Instant> instantes(List<String> valoresIso) {
        return valoresIso.stream().map(v -> OffsetDateTime.parse(v).toInstant()).toList();
    }

    private static List<Resposta> disparar(Requisicao requisicao) throws Exception {
        return Disparo.disparar(REQUISICOES, requisicao);
    }
}
