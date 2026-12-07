package com.exemplo.agendamento.domain;

import com.exemplo.agendamento.exception.RegraDeNegocioException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConsultaTest {

    private static final Instant INICIO = Instant.parse("2030-01-15T17:00:00Z");
    private static final Responsavel RECEPCAO = new Responsavel(1L, Papel.RECEPCAO);

    private final Paciente paciente = new Paciente("Paciente", "52998224725", "p@exemplo.com", null,
            LocalDate.of(1990, 1, 1), Instant.EPOCH);
    private final Medico medico = new Medico("Médico", "1234/SP", Especialidade.CARDIOLOGIA, "m@exemplo.com",
            Instant.EPOCH);

    @Test
    void consultaDura30MinutosENasceAgendada() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, INICIO.minusSeconds(3600 * 24));

        assertThat(Duration.between(consulta.getInicio(), consulta.getFim())).isEqualTo(Duration.ofMinutes(30));
        assertThat(consulta.getStatus()).isEqualTo(StatusConsulta.AGENDADA);
        assertThat(consulta.getCanceladaEm()).isNull();
    }

    @Test
    void cancelamentoPermitidoAteExatamenteDuasHorasAntes() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);

        assertThat(consulta.podeSerCanceladaEm(INICIO.minus(Duration.ofHours(3)))).isTrue();
        assertThat(consulta.podeSerCanceladaEm(INICIO.minus(Duration.ofHours(2)))).isTrue();
        assertThat(consulta.podeSerCanceladaEm(INICIO.minus(Duration.ofHours(2)).plusSeconds(1))).isFalse();
        assertThat(consulta.podeSerCanceladaEm(INICIO)).isFalse();
    }

    @Test
    void cancelarRegistraMotivoEData() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);
        Instant agora = INICIO.minus(Duration.ofDays(1));

        consulta.cancelar("Viagem", agora, RECEPCAO);

        assertThat(consulta.getStatus()).isEqualTo(StatusConsulta.CANCELADA);
        assertThat(consulta.getMotivoCancelamento()).isEqualTo("Viagem");
        assertThat(consulta.getCanceladaEm()).isEqualTo(agora);
        assertThat(consulta.isAgendada()).isFalse();
    }

    @Test
    void rejeitaAgendarNoPassadoOuNoInstanteAtual() {
        assertThatThrownBy(() -> Consulta.agendar(paciente, medico, INICIO, INICIO.plusSeconds(1)))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("passado");
        assertThatThrownBy(() -> Consulta.agendar(paciente, medico, INICIO, INICIO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("passado");
    }

    @Test
    void cancelarConsultaJaCanceladaNaoAlteraMotivoNemData() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);
        Instant primeiroCancelamento = INICIO.minus(Duration.ofDays(1));
        consulta.cancelar("Viagem", primeiroCancelamento, RECEPCAO);

        assertThatThrownBy(() -> consulta.cancelar("Outro motivo", INICIO.minus(Duration.ofHours(12)), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("já está cancelada");
        assertThat(consulta.getMotivoCancelamento()).isEqualTo("Viagem");
        assertThat(consulta.getCanceladaEm()).isEqualTo(primeiroCancelamento);
    }

    @Test
    void cancelarForaDoPrazoMantemConsultaAgendada() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);

        assertThatThrownBy(
                () -> consulta.cancelar("Viagem", INICIO.minus(Duration.ofHours(2)).plusSeconds(1), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("2 horas");
        assertThat(consulta.getStatus()).isEqualTo(StatusConsulta.AGENDADA);
        assertThat(consulta.getMotivoCancelamento()).isNull();
        assertThat(consulta.getCanceladaEm()).isNull();
    }

    @Test
    void cancelarGravaQuemCancelou() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);

        consulta.cancelar("Viagem", INICIO.minus(Duration.ofDays(1)), new Responsavel(42L, Papel.PACIENTE));

        assertThat(consulta.getCanceladaPorId()).isEqualTo(42L);
        assertThat(consulta.getCanceladaPorPapel()).isEqualTo(Papel.PACIENTE);
    }

    @Test
    void cancelamentoRecusadoNaoGravaResponsavel() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);

        assertThatThrownBy(() -> consulta.cancelar("Viagem", INICIO, new Responsavel(42L, Papel.PACIENTE)))
                .isInstanceOf(RegraDeNegocioException.class);
        assertThat(consulta.getCanceladaPorId()).isNull();
        assertThat(consulta.getCanceladaPorPapel()).isNull();
    }
}
