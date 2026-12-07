package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.support.Disparo;
import com.exemplo.agendamento.support.Disparo.Resposta;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.exemplo.agendamento.support.Disparo.MEDICO_OCUPADO;
import static com.exemplo.agendamento.support.Disparo.PACIENTE_OCUPADO;
import static com.exemplo.agendamento.support.Disparo.afirmarConflitosDeNegocio;
import static com.exemplo.agendamento.support.Disparo.afirmarSemErroDoServidor;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Agendamentos e reagendamentos disparados juntos (liberados por um latch) disputando o mesmo médico ou paciente:
 * os dois fluxos travam médico e depois paciente, então se serializam entre si e o perdedor recebe 409 de negócio.
 */
class AgendamentoEReagendamentoConcorrenciaIntegrationTest extends IntegracaoBase {

    @Autowired
    private JdbcTemplate jdbc;

    private ResultActions reagendar(long consultaId, OffsetDateTime novoInicio) throws Exception {
        return postJson("/api/consultas/" + consultaId + "/reagendamento",
                "{\"novoInicio\":\"" + novoInicio + "\"}");
    }

    @RepeatedTest(3)
    void agendamentosEReagendamentosDisputandoOMesmoHorarioDoMedico() throws Exception {
        int existentes = 5;
        int requisicoes = 10;
        long medico = criarMedico();
        OffsetDateTime base = daquiADias(70, 7, 0);
        List<Long> consultas = new ArrayList<>();
        for (int i = 0; i < existentes; i++) {
            consultas.add(idDe(agendar(criarPaciente(), medico, base.plusMinutes(30L * i))));
        }
        List<Long> pacientesNovos = new ArrayList<>();
        for (int i = 0; i < requisicoes / 2; i++) {
            pacientesNovos.add(criarPaciente());
        }
        OffsetDateTime alvo = daquiADias(71, 15, 0);

        // pares: agendam uma consulta nova no alvo; ímpares: reagendam uma das existentes para o alvo
        List<Resposta> respostas = Disparo.disparar(requisicoes, i -> i % 2 == 0
                ? agendar(pacientesNovos.get(i / 2), medico, alvo)
                : reagendar(consultas.get(i / 2), alvo));

        afirmarSemErroDoServidor(respostas);
        List<Integer> sucessos = new ArrayList<>();
        for (int i = 0; i < requisicoes; i++) {
            int esperado = i % 2 == 0 ? 201 : 200;
            int obtido = respostas.get(i).status();
            assertThat(obtido).as("requisição %d: %s", i, respostas.get(i)).isIn(esperado, 409);
            if (obtido == esperado) {
                sucessos.add(i);
            }
        }
        assertThat(sucessos).hasSize(1);
        assertThat(respostas).filteredOn(Resposta::conflito).hasSize(requisicoes - 1);
        afirmarConflitosDeNegocio(respostas, MEDICO_OCUPADO);

        int vencedor = sucessos.getFirst();
        boolean venceuAgendamento = vencedor % 2 == 0;
        assertThat(jdbc.queryForObject("""
                select count(*) from consultas
                where medico_id = ? and status = 'AGENDADA' and inicio = ?""",
                Integer.class, medico, Timestamp.from(alvo.toInstant()))).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from consultas where medico_id = ?", Integer.class, medico))
                .isEqualTo(existentes + (venceuAgendamento ? 1 : 0));
        assertThat(jdbc.queryForObject("""
                select count(*) from consultas_historico_horarios h join consultas c on c.id = h.consulta_id
                where c.medico_id = ?""", Integer.class, medico))
                .isEqualTo(venceuAgendamento ? 0 : 1);
        // quem perdeu (ou nem tentou vencer) continua no horário original
        for (int i = 0; i < existentes; i++) {
            boolean reagendadaComSucesso = !venceuAgendamento && vencedor / 2 == i;
            Timestamp inicio = jdbc.queryForObject(
                    "select inicio from consultas where id = ?", Timestamp.class, consultas.get(i));
            assertThat(inicio.toInstant()).as("consulta existente %d", i)
                    .isEqualTo(reagendadaComSucesso ? alvo.toInstant() : base.plusMinutes(30L * i).toInstant());
        }
    }

    @RepeatedTest(3)
    void agendamentoEReagendamentoDisputandoOMesmoHorarioDoPaciente() throws Exception {
        long paciente = criarPaciente();
        long medicoA = criarMedico();
        long medicoB = criarMedico();
        OffsetDateTime original = daquiADias(72, 8, 0);
        long existente = idDe(agendar(paciente, medicoA, original));
        OffsetDateTime alvo = daquiADias(73, 11, 0);

        // o reagendamento move a própria consulta do paciente para o alvo; o agendamento cria outra (médico B)
        // no mesmo alvo: o paciente não pode ficar com duas consultas sobrepostas
        List<Resposta> respostas = Disparo.disparar(2, i -> i == 0
                ? agendar(paciente, medicoB, alvo)
                : reagendar(existente, alvo));
        Resposta agendamento = respostas.get(0);
        Resposta reagendamento = respostas.get(1);

        afirmarSemErroDoServidor(respostas);
        assertThat(agendamento.status()).as("agendamento: %s", agendamento).isIn(201, 409);
        assertThat(reagendamento.status()).as("reagendamento: %s", reagendamento).isIn(200, 409);
        assertThat(respostas).filteredOn(Resposta::sucesso).hasSize(1);
        assertThat(respostas).filteredOn(Resposta::conflito).hasSize(1);
        afirmarConflitosDeNegocio(respostas, PACIENTE_OCUPADO);

        assertThat(jdbc.queryForObject("""
                select count(*) from consultas
                where paciente_id = ? and status = 'AGENDADA' and inicio = ?""",
                Integer.class, paciente, Timestamp.from(alvo.toInstant()))).isEqualTo(1);
        Timestamp inicioExistente = jdbc.queryForObject(
                "select inicio from consultas where id = ?", Timestamp.class, existente);
        Integer historicos = jdbc.queryForObject(
                "select count(*) from consultas_historico_horarios where consulta_id = ?", Integer.class, existente);
        if (reagendamento.sucesso()) {
            assertThat(inicioExistente.toInstant()).isEqualTo(alvo.toInstant());
            assertThat(historicos).isEqualTo(1);
            assertThat(contarAgendadasDoPaciente(paciente)).isEqualTo(1);
        } else {
            assertThat(inicioExistente.toInstant()).isEqualTo(original.toInstant());
            assertThat(historicos).isZero();
            assertThat(contarAgendadasDoPaciente(paciente)).isEqualTo(2);
        }
    }

    @Test
    void muitosAgendamentosEReagendamentosEmHorariosDiferentesNaoGeramErroInterno() throws Exception {
        int existentes = 10;
        int requisicoes = 20;
        long medico = criarMedico();
        OffsetDateTime base = daquiADias(74, 7, 0);
        List<Long> consultas = new ArrayList<>();
        for (int i = 0; i < existentes; i++) {
            consultas.add(idDe(agendar(criarPaciente(), medico, base.plusMinutes(30L * i))));
        }
        List<Long> pacientesNovos = new ArrayList<>();
        for (int i = 0; i < requisicoes / 2; i++) {
            pacientesNovos.add(criarPaciente());
        }
        // horários-alvo todos distintos e sem sobreposição (blocos de 30 minutos em outro dia): nenhum conflito real
        OffsetDateTime destinos = daquiADias(75, 7, 0);

        List<Resposta> respostas = Disparo.disparar(requisicoes, i -> i % 2 == 0
                ? agendar(pacientesNovos.get(i / 2), medico, destinos.plusMinutes(30L * i))
                : reagendar(consultas.get(i / 2), destinos.plusMinutes(30L * i)));

        // todas serializadas pelo lock do médico: espera na fila não pode virar 409 técnico nem 5xx
        afirmarSemErroDoServidor(respostas);
        for (int i = 0; i < requisicoes; i++) {
            assertThat(respostas.get(i).status()).as("requisição %d: %s", i, respostas.get(i))
                    .isEqualTo(i % 2 == 0 ? 201 : 200);
        }
        assertThat(jdbc.queryForObject("""
                select count(*) from consultas
                where medico_id = ? and status = 'AGENDADA' and inicio >= ?""",
                Integer.class, medico, Timestamp.from(destinos.toInstant()))).isEqualTo(requisicoes);
        assertThat(jdbc.queryForObject("""
                select count(*) from consultas_historico_horarios h join consultas c on c.id = h.consulta_id
                where c.medico_id = ?""", Integer.class, medico)).isEqualTo(existentes);
    }

    private int contarAgendadasDoPaciente(long paciente) {
        return jdbc.queryForObject(
                "select count(*) from consultas where status = 'AGENDADA' and paciente_id = ?", Integer.class, paciente);
    }
}
