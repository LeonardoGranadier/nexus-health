package com.exemplo.agendamento.domain;

import com.exemplo.agendamento.exception.RegraDeNegocioException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConsultaReagendamentoTest {

    private static final Instant INICIO = Instant.parse("2030-01-15T17:00:00Z");
    private static final Responsavel RECEPCAO = new Responsavel(1L, Papel.RECEPCAO);

    private final Paciente paciente = new Paciente("Paciente", "52998224725", "p@exemplo.com", null,
            LocalDate.of(1990, 1, 1), Instant.EPOCH);
    private final Medico medico = new Medico("Médico", "1234/SP", Especialidade.CARDIOLOGIA, "m@exemplo.com",
            Instant.EPOCH);

    @Test
    void reagendamentoPermitidoAteExatamenteDuasHorasAntes() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);

        assertThat(consulta.podeSerReagendadaEm(INICIO.minus(Duration.ofDays(1)))).isTrue();
        assertThat(consulta.podeSerReagendadaEm(INICIO.minus(Duration.ofHours(2)))).isTrue();
        assertThat(consulta.podeSerReagendadaEm(INICIO.minus(Duration.ofHours(2)).plusSeconds(1))).isFalse();
        assertThat(consulta.podeSerReagendadaEm(INICIO)).isFalse();
        assertThat(consulta.podeSerReagendadaEm(INICIO.plus(Duration.ofHours(1)))).isFalse();
    }

    @Test
    void reagendarTrocaHorarioMantendoDuracaoEDevolveHorarioAnterior() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);
        Instant novoInicio = INICIO.plus(Duration.ofDays(2));
        Instant agora = INICIO.minus(Duration.ofDays(1));

        HistoricoHorarioConsulta historico = consulta.reagendar(novoInicio, "Viagem", agora, RECEPCAO);

        assertThat(consulta.getInicio()).isEqualTo(novoInicio);
        assertThat(Duration.between(consulta.getInicio(), consulta.getFim())).isEqualTo(Consulta.DURACAO);
        assertThat(consulta.getStatus()).isEqualTo(StatusConsulta.AGENDADA);

        assertThat(historico.getConsulta()).isSameAs(consulta);
        assertThat(historico.getInicioAnterior()).isEqualTo(INICIO);
        assertThat(historico.getFimAnterior()).isEqualTo(INICIO.plus(Consulta.DURACAO));
        assertThat(historico.getInicioNovo()).isEqualTo(novoInicio);
        assertThat(historico.getFimNovo()).isEqualTo(novoInicio.plus(Consulta.DURACAO));
        assertThat(historico.getMotivo()).isEqualTo("Viagem");
        assertThat(historico.getReagendadaEm()).isEqualTo(agora);
    }

    @Test
    void reagendamentosSucessivosEncadeiamHorarios() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);
        Instant segundo = INICIO.plus(Duration.ofDays(1));
        Instant terceiro = INICIO.plus(Duration.ofDays(2));

        HistoricoHorarioConsulta h1 = consulta.reagendar(segundo, null, Instant.EPOCH, RECEPCAO);
        HistoricoHorarioConsulta h2 = consulta.reagendar(terceiro, null, Instant.EPOCH, RECEPCAO);

        assertThat(h1.getInicioAnterior()).isEqualTo(INICIO);
        assertThat(h2.getInicioAnterior()).isEqualTo(h1.getInicioNovo());
        assertThat(consulta.getInicio()).isEqualTo(terceiro);
    }

    @Test
    void reagendarConsultaCanceladaNaoMudaHorario() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);
        Instant agora = INICIO.minus(Duration.ofDays(1));
        consulta.cancelar("Viagem", agora, RECEPCAO);

        assertThatThrownBy(() -> consulta.reagendar(INICIO.plus(Duration.ofDays(2)), null, agora, RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("Não é permitido reagendar uma consulta cancelada");
        assertThat(consulta.getInicio()).isEqualTo(INICIO);
        assertThat(consulta.getFim()).isEqualTo(INICIO.plus(Consulta.DURACAO));
    }

    @Test
    void reagendarForaDoPrazoNaoMudaHorario() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);
        Instant agora = INICIO.minus(Duration.ofHours(2)).plusSeconds(1);

        assertThatThrownBy(() -> consulta.reagendar(INICIO.plus(Duration.ofDays(1)), null, agora, RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("2 horas");
        assertThat(consulta.getInicio()).isEqualTo(INICIO);
        assertThat(consulta.getFim()).isEqualTo(INICIO.plus(Consulta.DURACAO));
    }

    @Test
    void rejeitaReagendarParaHorarioNoPassado() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);
        Instant agora = INICIO.minus(Duration.ofDays(1));

        assertThatThrownBy(() -> consulta.reagendar(agora.minusSeconds(60), null, agora, RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("passado");
        assertThatThrownBy(() -> consulta.reagendar(agora, null, agora, RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("passado");
        assertThat(consulta.getInicio()).isEqualTo(INICIO);
    }

    @Test
    void rejeitaReagendarParaOMesmoHorario() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);

        assertThatThrownBy(() -> consulta.reagendar(INICIO, null, INICIO.minus(Duration.ofDays(1)), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("diferente");
        assertThat(consulta.getInicio()).isEqualTo(INICIO);
    }

    @Test
    void validarReagendamentoValidoNaoAlteraEstado() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);

        assertThatCode(() -> consulta.validarReagendamento(INICIO.plus(Duration.ofDays(1)),
                INICIO.minus(Duration.ofDays(1)))).doesNotThrowAnyException();
        assertThat(consulta.getInicio()).isEqualTo(INICIO);
        assertThat(consulta.getFim()).isEqualTo(INICIO.plus(Consulta.DURACAO));
        assertThat(consulta.getStatus()).isEqualTo(StatusConsulta.AGENDADA);
    }

    @Test
    void reagendarGravaQuemReagendouNoHistorico() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO, Instant.EPOCH);

        HistoricoHorarioConsulta historico = consulta.reagendar(INICIO.plus(Duration.ofDays(1)), null,
                INICIO.minus(Duration.ofDays(1)), new Responsavel(7L, Papel.ADMIN));

        assertThat(historico.getReagendadaPorId()).isEqualTo(7L);
        assertThat(historico.getReagendadaPorPapel()).isEqualTo(Papel.ADMIN);
    }
}
