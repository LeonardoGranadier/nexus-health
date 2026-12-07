package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.repository.ConsultaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Consultas de conflito do {@link ConsultaRepository} (SQL nativo com EXISTS e tstzrange &&):
 * intervalos semiabertos [inicio, fim), só consultas AGENDADAS, filtradas por médico/paciente,
 * e uso dos índices GiST parciais das exclusion constraints da V2.
 */
class ConflitoDeHorarioRepositoryIntegrationTest extends IntegracaoBase {

    private static final Duration MEIA_HORA = Duration.ofMinutes(30);

    @Autowired
    private ConsultaRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    private long inserir(long paciente, long medico, Instant inicio, String status) {
        String canceladaEm = "CANCELADA".equals(status) ? "now()" : "null";
        return jdbc.queryForObject("""
                        insert into consultas (paciente_id, medico_id, inicio, fim, status, cancelada_em)
                        values (?, ?, cast(? as timestamptz), cast(? as timestamptz) + interval '30 minutes', ?, %s)
                        returning id""".formatted(canceladaEm),
                Long.class, paciente, medico, inicio.toString(), inicio.toString(), status);
    }

    private long inserirAgendada(long paciente, long medico, Instant inicio) {
        return inserir(paciente, medico, inicio, "AGENDADA");
    }

    private boolean conflitoMedico(long medico, Instant inicio) {
        return repository.existeConflitoDoMedico(medico, inicio, inicio.plus(MEIA_HORA));
    }

    private boolean conflitoPaciente(long paciente, Instant inicio) {
        return repository.existeConflitoDoPaciente(paciente, inicio, inicio.plus(MEIA_HORA));
    }

    @Test
    void intervalosAdjacentesNaoConflitam() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        Instant inicio = Instant.parse("2031-03-10T13:00:00Z");
        inserirAgendada(paciente, medico, inicio);

        // [12:30, 13:00) e [13:30, 14:00) apenas encostam em [13:00, 13:30)
        assertThat(conflitoMedico(medico, inicio.minus(MEIA_HORA))).isFalse();
        assertThat(conflitoMedico(medico, inicio.plus(MEIA_HORA))).isFalse();
        assertThat(conflitoPaciente(paciente, inicio.minus(MEIA_HORA))).isFalse();
        assertThat(conflitoPaciente(paciente, inicio.plus(MEIA_HORA))).isFalse();
    }

    @Test
    void sobreposicaoParcialIdenticaOuContidaConflita() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        Instant inicio = Instant.parse("2031-03-11T13:00:00Z");
        Instant fim = inicio.plus(MEIA_HORA);
        inserirAgendada(paciente, medico, inicio);

        // 1 minuto de sobreposição no começo: [12:31, 13:01)
        assertThat(conflitoMedico(medico, inicio.minus(Duration.ofMinutes(29)))).isTrue();
        assertThat(conflitoPaciente(paciente, inicio.minus(Duration.ofMinutes(29)))).isTrue();
        // 1 minuto de sobreposição no fim: [13:29, 13:59)
        assertThat(conflitoMedico(medico, inicio.plus(Duration.ofMinutes(29)))).isTrue();
        assertThat(conflitoPaciente(paciente, inicio.plus(Duration.ofMinutes(29)))).isTrue();
        // intervalo idêntico
        assertThat(conflitoMedico(medico, inicio)).isTrue();
        assertThat(conflitoPaciente(paciente, inicio)).isTrue();
        // intervalo que contém a consulta: [12:00, 14:00)
        Instant antes = inicio.minus(Duration.ofHours(1));
        Instant depois = fim.plus(Duration.ofMinutes(30));
        assertThat(repository.existeConflitoDoMedico(medico, antes, depois)).isTrue();
        assertThat(repository.existeConflitoDoPaciente(paciente, antes, depois)).isTrue();
    }

    @Test
    void consultaCanceladaNaoConflita() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        Instant inicio = Instant.parse("2031-03-12T13:00:00Z");
        inserir(paciente, medico, inicio, "CANCELADA");

        assertThat(conflitoMedico(medico, inicio)).isFalse();
        assertThat(conflitoPaciente(paciente, inicio)).isFalse();
    }

    @Test
    void consultaDeOutroMedicoOuOutroPacienteNaoConflita() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        Instant inicio = Instant.parse("2031-03-13T13:00:00Z");
        inserirAgendada(paciente, medico, inicio);

        assertThat(conflitoMedico(criarMedico(), inicio)).isFalse();
        assertThat(conflitoPaciente(criarPaciente(), inicio)).isFalse();
        // controle: os próprios participantes conflitam
        assertThat(conflitoMedico(medico, inicio)).isTrue();
        assertThat(conflitoPaciente(paciente, inicio)).isTrue();
    }

    @Test
    void medicoIgnorandoConsultaDesconsideraAPropriaMasDetectaOutra() throws Exception {
        long medico = criarMedico();
        Instant inicio = Instant.parse("2031-03-14T13:00:00Z");
        long propria = inserirAgendada(criarPaciente(), medico, inicio);
        // outra consulta do mesmo médico logo em seguida: [13:30, 14:00)
        inserirAgendada(criarPaciente(), medico, inicio.plus(MEIA_HORA));

        assertThat(repository.existeConflitoDoMedicoIgnorandoConsulta(
                medico, inicio, inicio.plus(MEIA_HORA), propria)).isFalse();
        // [13:15, 13:45) cruza a própria (ignorada) e a outra
        Instant deslocado = inicio.plus(Duration.ofMinutes(15));
        assertThat(repository.existeConflitoDoMedicoIgnorandoConsulta(
                medico, deslocado, deslocado.plus(MEIA_HORA), propria)).isTrue();
    }

    @Test
    void pacienteIgnorandoConsultaDesconsideraAPropriaMasDetectaOutra() throws Exception {
        long paciente = criarPaciente();
        Instant inicio = Instant.parse("2031-03-15T13:00:00Z");
        long propria = inserirAgendada(paciente, criarMedico(), inicio);
        // outra consulta do mesmo paciente logo em seguida: [13:30, 14:00)
        inserirAgendada(paciente, criarMedico(), inicio.plus(MEIA_HORA));

        assertThat(repository.existeConflitoDoPacienteIgnorandoConsulta(
                paciente, inicio, inicio.plus(MEIA_HORA), propria)).isFalse();
        Instant deslocado = inicio.plus(Duration.ofMinutes(15));
        assertThat(repository.existeConflitoDoPacienteIgnorandoConsulta(
                paciente, deslocado, deslocado.plus(MEIA_HORA), propria)).isTrue();
    }

    @Test
    void detectaConflitoComHorarioInformadoEmOutroFuso() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        inserirAgendada(paciente, medico, Instant.parse("2031-03-16T13:00:00Z"));

        // 10:15 em -03:00 == 13:15Z: cruza [13:00Z, 13:30Z)
        Instant emOutroFuso = OffsetDateTime.parse("2031-03-16T10:15:00-03:00").toInstant();
        assertThat(conflitoMedico(medico, emOutroFuso)).isTrue();
        assertThat(conflitoPaciente(paciente, emOutroFuso)).isTrue();
        // 10:30 em -03:00 == 13:30Z: só encosta
        Instant encostado = OffsetDateTime.parse("2031-03-16T10:30:00-03:00").toInstant();
        assertThat(conflitoMedico(medico, encostado)).isFalse();
    }

    @Test
    void consultaDeConflitoUsaOsIndicesGistDasExclusionConstraints() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        inserirAgendada(paciente, medico, Instant.parse("2031-03-17T13:00:00Z"));

        // as duas exclusion constraints indexam tstzrange(inicio, fim); o planner pode usar qualquer uma delas
        assertThat(planoDeConflito("medico_id", medico))
                .containsPattern("Index Scan using ex_consultas_(medico|paciente)_sem_sobreposicao")
                .contains("Index Cond: (tstzrange(inicio, fim");
        assertThat(planoDeConflito("paciente_id", paciente))
                .containsPattern("Index Scan using ex_consultas_(medico|paciente)_sem_sobreposicao")
                .contains("Index Cond: (tstzrange(inicio, fim");
    }

    private String planoDeConflito(String coluna, long id) {
        // mesmo SQL das consultas de conflito do ConsultaRepository, com os parâmetros como literais
        String sql = """
                explain select exists (
                    select 1 from consultas c
                    where c.%s = %d
                      and c.status = 'AGENDADA'
                      and tstzrange(c.inicio, c.fim, '[)')
                          && tstzrange(timestamptz '2031-03-10 13:00:00+00', timestamptz '2031-03-10 13:30:00+00', '[)'))
                """.formatted(coluna, id);
        return jdbc.execute((ConnectionCallback<String>) conexao -> {
            try (Statement stmt = conexao.createStatement()) {
                try {
                    stmt.execute("set enable_seqscan = off");
                    List<String> linhas = new ArrayList<>();
                    try (ResultSet rs = stmt.executeQuery(sql)) {
                        while (rs.next()) {
                            linhas.add(rs.getString(1));
                        }
                    }
                    return String.join("\n", linhas);
                } finally {
                    stmt.execute("reset enable_seqscan");
                }
            }
        });
    }
}
