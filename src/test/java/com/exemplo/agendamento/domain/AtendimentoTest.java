package com.exemplo.agendamento.domain;

import com.exemplo.agendamento.exception.RegraDeNegocioException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AtendimentoTest {

    private static final Instant INICIO = Instant.parse("2030-01-10T13:00:00Z");
    private static final Responsavel RECEPCAO = new Responsavel(10L, Papel.RECEPCAO);
    private static final Responsavel MEDICO = new Responsavel(20L, Papel.MEDICO);

    private static Consulta consulta() {
        Paciente paciente = new Paciente("Paciente Fictício", "52998224725", "p@exemplo.com", null,
                LocalDate.of(1990, 1, 1), INICIO.minus(Duration.ofDays(30)));
        Medico medico = new Medico("Médico Fictício", "1234/SP", Especialidade.CLINICA_GERAL, "m@exemplo.com",
                INICIO.minus(Duration.ofDays(30)));
        return Consulta.agendar(paciente, medico, INICIO, INICIO.minus(Duration.ofDays(7)));
    }

    private static Atendimento aguardando() {
        return Atendimento.checkin(consulta(), INICIO.minus(Duration.ofMinutes(20)), RECEPCAO);
    }

    @Test
    void checkinColocaNaFilaComoAguardando() {
        Instant agora = INICIO.minus(Duration.ofMinutes(20));
        Atendimento atendimento = Atendimento.checkin(consulta(), agora, RECEPCAO);

        assertThat(atendimento.getStatus()).isEqualTo(StatusAtendimento.AGUARDANDO);
        assertThat(atendimento.getCheckinEm()).isEqualTo(agora);
        assertThat(atendimento.getCheckinPorId()).isEqualTo(10L);
        assertThat(atendimento.getCheckinPorPapel()).isEqualTo(Papel.RECEPCAO);
        assertThat(atendimento.getChamadoEm()).isNull();
        assertThat(atendimento.getEncerradoEm()).isNull();

        HistoricoStatusAtendimento historico = atendimento.historicoDoCheckin();
        assertThat(historico.getStatusAnterior()).isEqualTo(StatusAtendimento.AGENDADO);
        assertThat(historico.getStatusNovo()).isEqualTo(StatusAtendimento.AGUARDANDO);
        assertThat(historico.getAlteradoEm()).isEqualTo(agora);
        assertThat(historico.getAlteradoPorId()).isEqualTo(10L);
    }

    @Test
    void janelaDeCheckinVaiDeUmaHoraAntesAteOFimDaConsulta() {
        Instant abertura = INICIO.minus(Atendimento.ANTECEDENCIA_MAXIMA_CHECKIN);
        Instant fim = INICIO.plus(Consulta.DURACAO);

        assertThat(Atendimento.checkin(consulta(), abertura, RECEPCAO).getStatus())
                .isEqualTo(StatusAtendimento.AGUARDANDO);
        assertThat(Atendimento.checkin(consulta(), fim.minusMillis(1), RECEPCAO).getStatus())
                .isEqualTo(StatusAtendimento.AGUARDANDO);
        assertThatThrownBy(() -> Atendimento.checkin(consulta(), abertura.minusSeconds(1), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("Check-in permitido somente a partir de 1 hora antes do início da consulta");
        assertThatThrownBy(() -> Atendimento.checkin(consulta(), fim, RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("Check-in não permitido depois do fim do horário da consulta");
    }

    @Test
    void naoFazCheckinDeConsultaCancelada() {
        Consulta consulta = consulta();
        consulta.cancelar("Desistência", INICIO.minus(Duration.ofDays(1)), RECEPCAO);

        assertThatThrownBy(() -> Atendimento.checkin(consulta, INICIO.minus(Duration.ofMinutes(10)), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("Não é permitido fazer check-in de consulta cancelada");
    }

    @Test
    void fluxoCompletoGravaAsMarcasDeTempoEOHistorico() {
        Atendimento atendimento = aguardando();
        Instant t1 = INICIO.plusSeconds(10);
        Instant t2 = INICIO.plusSeconds(60);
        Instant t3 = INICIO.plusSeconds(1500);

        HistoricoStatusAtendimento chamado = atendimento.chamar(t1, MEDICO);
        HistoricoStatusAtendimento iniciado = atendimento.iniciar(t2, MEDICO);
        HistoricoStatusAtendimento finalizado = atendimento.finalizar(t3, MEDICO);

        assertThat(atendimento.getStatus()).isEqualTo(StatusAtendimento.FINALIZADO);
        assertThat(atendimento.getChamadoEm()).isEqualTo(t1);
        assertThat(atendimento.getIniciadoEm()).isEqualTo(t2);
        assertThat(atendimento.getEncerradoEm()).isEqualTo(t3);
        assertThat(chamado.getStatusAnterior()).isEqualTo(StatusAtendimento.AGUARDANDO);
        assertThat(chamado.getStatusNovo()).isEqualTo(StatusAtendimento.CHAMADO);
        assertThat(iniciado.getStatusAnterior()).isEqualTo(StatusAtendimento.CHAMADO);
        assertThat(finalizado.getStatusAnterior()).isEqualTo(StatusAtendimento.EM_ATENDIMENTO);
        assertThat(finalizado.getStatusNovo()).isEqualTo(StatusAtendimento.FINALIZADO);
        assertThat(finalizado.getAlteradoPorPapel()).isEqualTo(Papel.MEDICO);
        assertThat(finalizado.getMotivo()).isNull();
    }

    @Test
    void naoComparecimentoSoDepoisDeChamado() {
        Atendimento atendimento = aguardando();
        assertThatThrownBy(() -> atendimento.registrarNaoComparecimento(INICIO, RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("Atendimento com status AGUARDANDO não pode passar para NAO_COMPARECEU");

        atendimento.chamar(INICIO, RECEPCAO);
        atendimento.registrarNaoComparecimento(INICIO.plusSeconds(300), RECEPCAO);

        assertThat(atendimento.getStatus()).isEqualTo(StatusAtendimento.NAO_COMPARECEU);
        assertThat(atendimento.getEncerradoEm()).isEqualTo(INICIO.plusSeconds(300));
    }

    @Test
    void cancelaAguardandoOuChamadoComMotivo() {
        Atendimento aguardando = aguardando();
        HistoricoStatusAtendimento historico = aguardando.cancelar("Paciente desistiu", INICIO, RECEPCAO);
        assertThat(aguardando.getStatus()).isEqualTo(StatusAtendimento.CANCELADO);
        assertThat(aguardando.getMotivoCancelamento()).isEqualTo("Paciente desistiu");
        assertThat(aguardando.getEncerradoEm()).isEqualTo(INICIO);
        assertThat(historico.getMotivo()).isEqualTo("Paciente desistiu");

        Atendimento chamado = aguardando();
        chamado.chamar(INICIO, RECEPCAO);
        chamado.cancelar("Check-in errado", INICIO.plusSeconds(5), RECEPCAO);
        assertThat(chamado.getStatus()).isEqualTo(StatusAtendimento.CANCELADO);
    }

    @Test
    void naoCancelaDepoisDeIniciado() {
        Atendimento atendimento = aguardando();
        atendimento.chamar(INICIO, MEDICO);
        atendimento.iniciar(INICIO.plusSeconds(10), MEDICO);

        assertThatThrownBy(() -> atendimento.cancelar("x", INICIO.plusSeconds(20), MEDICO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("Atendimento com status EM_ATENDIMENTO não pode passar para CANCELADO");
        assertThat(atendimento.getStatus()).isEqualTo(StatusAtendimento.EM_ATENDIMENTO);
        assertThat(atendimento.getMotivoCancelamento()).isNull();
    }

    @Test
    void transicaoInvalidaNaoAlteraNada() {
        Atendimento atendimento = aguardando();

        assertThatThrownBy(() -> atendimento.iniciar(INICIO, MEDICO))
                .hasMessage("Atendimento com status AGUARDANDO não pode passar para EM_ATENDIMENTO");
        assertThatThrownBy(() -> atendimento.finalizar(INICIO, MEDICO))
                .hasMessage("Atendimento com status AGUARDANDO não pode passar para FINALIZADO");
        assertThat(atendimento.getStatus()).isEqualTo(StatusAtendimento.AGUARDANDO);
        assertThat(atendimento.getIniciadoEm()).isNull();
        assertThat(atendimento.getEncerradoEm()).isNull();
    }

    @Test
    void atendimentoEncerradoNaoMudaMais() {
        Atendimento atendimento = aguardando();
        atendimento.cancelar("Desistência", INICIO, RECEPCAO);

        assertThatThrownBy(() -> atendimento.chamar(INICIO.plusSeconds(1), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("Atendimento com status CANCELADO não pode passar para CHAMADO");
        assertThat(atendimento.getChamadoEm()).isNull();
    }

    // ---------- tempo de espera e duração ----------

    @Test
    void esperaCorreAteOInicioEDuracaoAteOTermino() {
        Atendimento atendimento = aguardando(); // check-in 20 min antes do início
        Instant checkin = atendimento.getCheckinEm();

        assertThat(atendimento.tempoDeEspera(checkin.plus(Duration.ofMinutes(7)))).isEqualTo(Duration.ofMinutes(7));
        assertThat(atendimento.duracao(checkin.plus(Duration.ofMinutes(7)))).isNull();

        atendimento.chamar(checkin.plus(Duration.ofMinutes(15)), MEDICO);
        atendimento.iniciar(checkin.plus(Duration.ofMinutes(18)), MEDICO);
        Instant depois = checkin.plus(Duration.ofMinutes(30));
        assertThat(atendimento.tempoDeEspera(depois)).isEqualTo(Duration.ofMinutes(18));
        assertThat(atendimento.duracao(depois)).isEqualTo(Duration.ofMinutes(12));

        atendimento.finalizar(checkin.plus(Duration.ofMinutes(43)), MEDICO);
        Instant muitoDepois = checkin.plus(Duration.ofHours(5));
        assertThat(atendimento.tempoDeEspera(muitoDepois)).isEqualTo(Duration.ofMinutes(18));
        assertThat(atendimento.duracao(muitoDepois)).isEqualTo(Duration.ofMinutes(25));
    }

    @Test
    void esperaDeQuemSaiuDaFilaSemAtendimentoParaNoEncerramento() {
        Atendimento cancelado = aguardando();
        Instant checkin = cancelado.getCheckinEm();
        cancelado.cancelar("Desistência", checkin.plus(Duration.ofMinutes(9)), RECEPCAO);
        assertThat(cancelado.tempoDeEspera(checkin.plus(Duration.ofHours(2)))).isEqualTo(Duration.ofMinutes(9));
        assertThat(cancelado.duracao(checkin.plus(Duration.ofHours(2)))).isNull();

        Atendimento ausente = aguardando();
        ausente.chamar(checkin.plus(Duration.ofMinutes(10)), RECEPCAO);
        ausente.registrarNaoComparecimento(checkin.plus(Duration.ofMinutes(16)), RECEPCAO);
        assertThat(ausente.tempoDeEspera(checkin.plus(Duration.ofHours(2)))).isEqualTo(Duration.ofMinutes(16));
    }

    @Test
    void esperaNuncaENegativa() {
        Atendimento atendimento = aguardando();
        assertThat(atendimento.tempoDeEspera(atendimento.getCheckinEm().minusSeconds(5))).isEqualTo(Duration.ZERO);
    }
}
