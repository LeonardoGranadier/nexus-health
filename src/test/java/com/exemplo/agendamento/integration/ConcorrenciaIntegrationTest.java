package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.support.Disparo;
import com.exemplo.agendamento.support.Disparo.Requisicao;
import com.exemplo.agendamento.support.Disparo.Resposta;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.exemplo.agendamento.support.Disparo.MEDICO_OCUPADO;
import static com.exemplo.agendamento.support.Disparo.PACIENTE_OCUPADO;
import static com.exemplo.agendamento.support.Disparo.afirmarConflitosDeNegocio;
import static com.exemplo.agendamento.support.Disparo.afirmarSemErroDoServidor;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Dispara várias requisições ao mesmo tempo (liberadas juntas por um latch) e verifica
 * que apenas uma consulta é criada para o mesmo horário.
 */
class ConcorrenciaIntegrationTest extends IntegracaoBase {

    private static final int REQUISICOES = 10;

    @Autowired
    private JdbcTemplate jdbc;

    @RepeatedTest(3)
    void mesmoHorarioMesmoMedicoPacientesDiferentes() throws Exception {
        long medico = criarMedico();
        List<Long> pacientes = new ArrayList<>();
        for (int i = 0; i < REQUISICOES; i++) {
            pacientes.add(criarPaciente());
        }
        OffsetDateTime inicio = daquiADias(15, 9, 0);

        List<Resposta> respostas = disparar(i -> agendar(pacientes.get(i), medico, inicio));
        List<Integer> statusHttp = respostas.stream().map(Resposta::status).toList();

        afirmarSemErroDoServidor(respostas);
        assertThat(statusHttp).containsOnly(201, 409);
        assertThat(statusHttp).filteredOn(s -> s == 201).hasSize(1);
        assertThat(statusHttp).filteredOn(s -> s == 409).hasSize(REQUISICOES - 1);
        afirmarConflitosDeNegocio(respostas, MEDICO_OCUPADO);
        assertThat(contarAgendadas("medico_id", medico)).isEqualTo(1);
    }

    @Test
    void requisicoesDuplicadasIdenticas() throws Exception {
        long medico = criarMedico();
        long paciente = criarPaciente();
        OffsetDateTime inicio = daquiADias(16, 15, 0);

        List<Resposta> respostas = disparar(i -> agendar(paciente, medico, inicio));
        List<Integer> statusHttp = respostas.stream().map(Resposta::status).toList();

        afirmarSemErroDoServidor(respostas);
        assertThat(statusHttp).filteredOn(s -> s == 201).hasSize(1);
        assertThat(statusHttp).filteredOn(s -> s == 409).hasSize(REQUISICOES - 1);
        afirmarConflitosDeNegocio(respostas, MEDICO_OCUPADO, PACIENTE_OCUPADO);
        assertThat(contarAgendadas("paciente_id", paciente)).isEqualTo(1);
    }

    @Test
    void mesmoPacienteMedicosDiferentesHorariosSobrepostos() throws Exception {
        long paciente = criarPaciente();
        List<Long> medicos = new ArrayList<>();
        for (int i = 0; i < REQUISICOES; i++) {
            medicos.add(criarMedico());
        }
        OffsetDateTime inicio = daquiADias(17, 10, 0);

        // Médicos diferentes disputam o mesmo horário válido da grade para um único paciente.
        List<Resposta> respostas = disparar(i -> agendar(paciente, medicos.get(i), inicio));
        List<Integer> statusHttp = respostas.stream().map(Resposta::status).toList();

        afirmarSemErroDoServidor(respostas);
        assertThat(statusHttp).filteredOn(s -> s == 201).hasSize(1);
        assertThat(statusHttp).filteredOn(s -> s == 409).hasSize(REQUISICOES - 1);
        afirmarConflitosDeNegocio(respostas, PACIENTE_OCUPADO);
        assertThat(contarAgendadas("paciente_id", paciente)).isEqualTo(1);
    }

    private int contarAgendadas(String coluna, long id) {
        return jdbc.queryForObject(
                "select count(*) from consultas where status = 'AGENDADA' and " + coluna + " = ?", Integer.class, id);
    }

    private static List<Resposta> disparar(Requisicao requisicao) throws Exception {
        return Disparo.disparar(REQUISICOES, requisicao);
    }
}
