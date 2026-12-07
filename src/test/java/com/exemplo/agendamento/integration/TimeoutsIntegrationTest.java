package com.exemplo.agendamento.integration;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Limites de espera configurados no application.yml (connection-timeout do Hikari, lock_timeout e
 * statement_timeout da sessão): uma transação que segura um lock não deixa as requisições presas.
 */
class TimeoutsIntegrationTest extends IntegracaoBase {

    private static final Duration LOCK_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration STATEMENT_TIMEOUT = Duration.ofSeconds(10);

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    @Test
    void conexoesDoPoolTemLockTimeoutEStatementTimeout() throws Exception {
        assertThat(jdbc.queryForObject("show lock_timeout", String.class)).isEqualTo("3s");
        assertThat(jdbc.queryForObject("show statement_timeout", String.class)).isEqualTo("10s");
        assertThat(dataSource.unwrap(HikariDataSource.class).getConnectionTimeout()).isEqualTo(5000L);
    }

    @Test
    void agendamentoNaoFicaPresoEsperandoLockDeOutraTransacao() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        OffsetDateTime inicio = daquiADias(61, 9, 0);

        Connection conexao = travarLinha("select id from medicos where id = ? for update", medico);
        try {
            long antes = System.nanoTime();
            ResultActions resultado = agendar(paciente, medico, inicio);
            Duration espera = Duration.ofNanos(System.nanoTime() - antes);

            resultado.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.title").value("Conflito de concorrência"));
            assertThat(espera).isGreaterThanOrEqualTo(LOCK_TIMEOUT.minusSeconds(1)).isLessThan(STATEMENT_TIMEOUT);
        } finally {
            liberar(conexao);
        }

        // lock solto: pool e médico continuam utilizáveis
        agendar(paciente, medico, inicio).andExpect(status().isCreated());
    }

    @Test
    void reagendamentoNaoFicaPresoEsperandoLockDaConsulta() throws Exception {
        long id = idDe(agendar(criarPaciente(), criarMedico(), daquiADias(62, 9, 0)).andExpect(status().isCreated()));
        OffsetDateTime novoInicio = daquiADias(62, 10, 0);
        String corpo = "{\"novoInicio\":\"" + novoInicio + "\"}";

        Connection conexao = travarLinha("select id from consultas where id = ? for update", id);
        try {
            long antes = System.nanoTime();
            ResultActions resultado = postJson("/api/consultas/" + id + "/reagendamento", corpo);
            Duration espera = Duration.ofNanos(System.nanoTime() - antes);

            resultado.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.title").value("Conflito de concorrência"));
            assertThat(espera).isLessThan(STATEMENT_TIMEOUT);
        } finally {
            liberar(conexao);
        }

        postJson("/api/consultas/" + id + "/reagendamento", corpo).andExpect(status().isOk());
    }

    /** Abre uma transação separada (fora do Spring) que segura o lock da linha até {@link #liberar}. */
    private Connection travarLinha(String sql, long id) throws Exception {
        Connection conexao = dataSource.getConnection();
        try {
            conexao.setAutoCommit(false);
            try (PreparedStatement stmt = conexao.prepareStatement(sql)) {
                stmt.setLong(1, id);
                try (ResultSet rs = stmt.executeQuery()) {
                    assertThat(rs.next()).as("linha travada existe").isTrue();
                }
            }
            return conexao;
        } catch (Exception | AssertionError e) {
            liberar(conexao);
            throw e;
        }
    }

    private static void liberar(Connection conexao) throws Exception {
        try {
            conexao.rollback();
            conexao.setAutoCommit(true);
        } finally {
            conexao.close();
        }
    }
}
