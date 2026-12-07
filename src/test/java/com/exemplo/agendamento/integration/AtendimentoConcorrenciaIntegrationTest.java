package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.service.AtendimentoService;
import com.exemplo.agendamento.support.Disparo;
import com.exemplo.agendamento.support.Disparo.Resposta;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.exemplo.agendamento.support.Disparo.afirmarConflitosDeNegocio;
import static com.exemplo.agendamento.support.Disparo.afirmarSemErroDoServidor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Ações da fila disparadas ao mesmo tempo (liberadas juntas por um latch). */
class AtendimentoConcorrenciaIntegrationTest extends AtendimentoIntegracaoBase {

    private static final int REQUISICOES = 8;

    private static List<Integer> codigos(List<Resposta> respostas) {
        return respostas.stream().map(Resposta::status).toList();
    }

    @RepeatedTest(3)
    void checkinsSimultaneosDaMesmaConsultaCriamUmAtendimento() throws Exception {
        long consulta = idDe(agendar(criarPaciente(), criarMedico(), daquiADias(70, 9, 0)));

        List<Resposta> respostas = comConsultaPertoDeAgora(consulta, () -> Disparo.disparar(REQUISICOES,
                i -> mockMvc.perform(post("/api/consultas/{id}/check-in", consulta))));

        afirmarSemErroDoServidor(respostas);
        assertThat(codigos(respostas)).containsOnly(201, 409);
        assertThat(codigos(respostas)).filteredOn(s -> s == 201).hasSize(1);
        afirmarConflitosDeNegocio(respostas, AtendimentoService.CHECKIN_JA_REALIZADO);
        assertThat(jdbc.queryForObject("select count(*) from atendimentos where consulta_id = ?", Integer.class,
                consulta)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                select count(*) from atendimentos_historico_status h join atendimentos a on a.id = h.atendimento_id
                where a.consulta_id = ?""", Integer.class, consulta)).isEqualTo(1);
    }

    @RepeatedTest(3)
    void medicoChamandoVariosAtendimentosAoMesmoTempoFicaComUm() throws Exception {
        long medico = criarMedico();
        OffsetDateTime base = daquiADias(71, 7, 0);
        List<Long> atendimentos = new ArrayList<>();
        for (int i = 0; i < REQUISICOES; i++) {
            long consulta = idDe(agendar(criarPaciente(), medico, base.plusMinutes(30L * i)));
            long atendimento = idDe(checkin(consulta).andExpect(status().isCreated()));
            atendimentos.add(atendimento);
        }

        List<Resposta> respostas = Disparo.disparar(REQUISICOES, i -> acao(atendimentos.get(i), "chamar"));

        afirmarSemErroDoServidor(respostas);
        assertThat(codigos(respostas)).containsOnly(200, 409);
        assertThat(codigos(respostas)).filteredOn(s -> s == 200).hasSize(1);
        afirmarConflitosDeNegocio(respostas, AtendimentoService.MEDICO_OCUPADO);
        assertThat(jdbc.queryForObject(
                "select count(*) from atendimentos where medico_id = ? and status = 'CHAMADO'",
                Integer.class, medico)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                select count(*) from atendimentos_historico_status h join atendimentos a on a.id = h.atendimento_id
                where a.medico_id = ? and h.status_novo = 'CHAMADO'""", Integer.class, medico)).isEqualTo(1);
    }

    @Test
    void mesmaAcaoRepetidaAoMesmoTempoValeUmaVez() throws Exception {
        long consulta = idDe(agendar(criarPaciente(), criarMedico(), daquiADias(72, 9, 0)));
        long atendimento = idDe(checkin(consulta).andExpect(status().isCreated()));

        List<Resposta> respostas = Disparo.disparar(REQUISICOES, i -> acao(atendimento, "chamar"));

        // serializadas pelo lock: a primeira chama, as outras já encontram CHAMADO
        afirmarSemErroDoServidor(respostas);
        assertThat(codigos(respostas)).containsOnly(200, 422);
        assertThat(codigos(respostas)).filteredOn(s -> s == 200).hasSize(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from atendimentos_historico_status where atendimento_id = ?",
                Integer.class, atendimento)).isEqualTo(2);
    }

    @RepeatedTest(3)
    void chamarProximoAoMesmoTempoChamaSomenteUmPaciente() throws Exception {
        long medico = criarMedico();
        OffsetDateTime base = daquiADias(76, 7, 0);
        for (int i = 0; i < REQUISICOES; i++) {
            long consulta = idDe(agendar(criarPaciente(), medico, base.plusMinutes(30L * i)));
            checkin(consulta).andExpect(status().isCreated());
        }
        String dia = base.toLocalDate().toString();

        List<Resposta> respostas = Disparo.disparar(REQUISICOES + 2, i -> mockMvc.perform(
                post("/api/medicos/{id}/fila/chamar-proximo", medico).param("data", dia)));

        // O índice parcial impede mais de um paciente chamado ou em atendimento.
        afirmarSemErroDoServidor(respostas);
        assertThat(codigos(respostas)).containsOnly(200, 409);
        assertThat(codigos(respostas)).filteredOn(s -> s == 200).hasSize(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from atendimentos where medico_id = ? and status = 'CHAMADO'",
                Integer.class, medico)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                select count(*) from atendimentos_historico_status h join atendimentos a on a.id = h.atendimento_id
                where a.medico_id = ? and h.status_novo = 'CHAMADO'""", Integer.class, medico))
                .isEqualTo(1);
    }
}
