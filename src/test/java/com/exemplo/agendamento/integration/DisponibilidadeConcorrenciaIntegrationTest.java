package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.support.Disparo;
import com.exemplo.agendamento.support.Disparo.Resposta;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import static com.exemplo.agendamento.support.Disparo.MEDICO_OCUPADO;
import static com.exemplo.agendamento.support.Disparo.afirmarConflitosDeNegocio;
import static com.exemplo.agendamento.support.Disparo.afirmarSemErroDoServidor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Disputas entre mudanças de disponibilidade e agendamentos. O que se verifica é o invariante no banco: nenhuma
 * consulta agendada dentro de um bloqueio criado com sucesso, nenhum feriado que "esconda" consulta do dia, e a
 * agenda final igual a uma das agendas enviadas (nunca uma mistura).
 */
class DisponibilidadeConcorrenciaIntegrationTest extends DisponibilidadeIntegracaoBase {

    private static final int REQUISICOES = 8;
    private static final String BLOQUEIO_COM_CONSULTAS = "O período cruza consultas já agendadas do médico; "
            + "remarque ou cancele essas consultas antes de bloquear a agenda";

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void bloqueioEAgendamentosSimultaneosNuncaDeixamConsultaDentroDoBloqueio() throws Exception {
        long medico = criarMedicoComAgenda();
        LocalDate dia = diaExclusivo();
        List<Long> pacientes = pacientes(REQUISICOES);

        // índice 0 bloqueia 13:00–15:00; os demais tentam 13:00, 13:30, 14:00 e 14:30 com pacientes distintos
        List<Resposta> respostas = Disparo.disparar(REQUISICOES, i -> i == 0
                ? bloquear(medico, as(dia, 13, 0), as(dia, 15, 0))
                : agendar(pacientes.get(i), medico, as(dia, 13, 0).plusMinutes(30L * (i % 4))));

        afirmarSemErroDoServidor(respostas);
        afirmarConflitosDeNegocio(respostas, MEDICO_OCUPADO, BLOQUEIO_COM_CONSULTAS);
        int bloqueios = contar("select count(*) from bloqueios_agenda where medico_id = ?", medico);
        int consultas = consultasAgendadas(medico, dia, 13, 15);
        assertThat(bloqueios * consultas).as("bloqueio criado com consulta dentro dele").isZero();
        assertThat(respostas.get(0).sucesso()).isEqualTo(bloqueios == 1);
        assertThat(respostas.stream().skip(1).filter(Resposta::sucesso).count()).isEqualTo(consultas);
        if (bloqueios == 1) {
            assertThat(respostas.subList(1, respostas.size())).filteredOn(r -> r.status() == 422)
                    .allSatisfy(r -> assertThat(r.detail()).isEqualTo(FORA_DA_DISPONIBILIDADE + "agenda bloqueada"));
        }
    }

    @Test
    void feriadoEAgendamentosSimultaneosReportamTodasAsConsultasDoDia() throws Exception {
        long medico = criarMedicoComAgenda();
        LocalDate dia = diaExclusivo();
        List<Long> pacientes = pacientes(REQUISICOES);
        List<ResultActions> cadastroDoFeriado = new ArrayList<>();

        List<Resposta> respostas = Disparo.disparar(REQUISICOES, i -> {
            if (i == 0) {
                ResultActions resultado = cadastrarFeriado(dia);
                cadastroDoFeriado.add(resultado);
                return resultado;
            }
            return agendar(pacientes.get(i), medico, as(dia, 8, 0).plusMinutes(30L * i));
        });

        afirmarSemErroDoServidor(respostas);
        assertThat(respostas.get(0).status()).isEqualTo(201);
        List<Long> agendadasNoDia = jdbc.queryForList("""
                        select id from consultas where medico_id = ? and status = 'AGENDADA'
                        and inicio >= ? and inicio < ?""", Long.class, medico,
                Timestamp.from(dia.atStartOfDay(FUSO).toInstant()),
                Timestamp.from(dia.plusDays(1).atStartOfDay(FUSO).toInstant()));
        List<Number> afetadas = JsonPath.read(cadastroDoFeriado.get(0).andReturn().getResponse()
                .getContentAsString(), "$.consultasAfetadas");
        // toda consulta que entrou foi confirmada antes do feriado e aparece na resposta; as demais viram 422
        assertThat(afetadas.stream().map(Number::longValue).toList()).containsAll(agendadasNoDia);
        assertThat(respostas.stream().skip(1).filter(Resposta::sucesso).count()).isEqualTo(agendadasNoDia.size());
        assertThat(respostas.subList(1, respostas.size())).filteredOn(r -> !r.sucesso())
                .allSatisfy(r -> assertThat(r.detail()).isEqualTo(FORA_DA_DISPONIBILIDADE + "feriado (Feriado fictício)"));
    }

    @Test
    void definicoesSimultaneasDaAgendaTerminamComUmaAgendaInteira() throws Exception {
        long medico = criarMedico();
        String[] inicios = {"06:00", "06:30", "07:00", "07:30", "08:00", "08:30", "09:00", "09:30"};

        List<Resposta> respostas = Disparo.disparar(REQUISICOES,
                i -> definirAgenda(mockMvc, medico, agenda(inicios[i], "18:00")));

        afirmarSemErroDoServidor(respostas);
        assertThat(respostas).allSatisfy(r -> assertThat(r.status()).as("resposta: %s", r).isEqualTo(200));
        assertThat(contar("select count(*) from horarios_atendimento where medico_id = ?", medico)).isEqualTo(7);
        assertThat(contar("select count(*) from intervalos_atendimento where medico_id = ?", medico)).isEqualTo(14);
        assertThat(jdbc.queryForList("select distinct hora_inicio from horarios_atendimento where medico_id = ?",
                LocalTime.class, medico)).hasSize(1);
    }

    @Test
    void variosPacientesNoMesmoHorarioDisponivelSoUmConsegue() throws Exception {
        long medico = criarMedicoComAgenda();
        LocalDate dia = diaExclusivo();
        List<Long> pacientes = pacientes(REQUISICOES);

        List<Resposta> respostas = Disparo.disparar(REQUISICOES, i -> agendar(pacientes.get(i), medico, as(dia, 10, 0)));

        afirmarSemErroDoServidor(respostas);
        afirmarConflitosDeNegocio(respostas, MEDICO_OCUPADO);
        assertThat(respostas).filteredOn(Resposta::sucesso).hasSize(1);
        assertThat(respostas).filteredOn(Resposta::conflito).hasSize(REQUISICOES - 1);
        assertThat(consultasAgendadas(medico, dia, 10, 11)).isEqualTo(1);
    }

    private List<Long> pacientes(int quantidade) throws Exception {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < quantidade; i++) {
            ids.add(criarPaciente());
        }
        return ids;
    }

    private int contar(String sql, long medico) {
        return jdbc.queryForObject(sql, Integer.class, medico);
    }

    private int consultasAgendadas(long medico, LocalDate dia, int deHora, int ateHora) {
        return jdbc.queryForObject("""
                        select count(*) from consultas where medico_id = ? and status = 'AGENDADA'
                        and inicio < ? and fim > ?""", Integer.class, medico,
                Timestamp.from(as(dia, ateHora, 0).toInstant()), Timestamp.from(as(dia, deHora, 0).toInstant()));
    }
}
