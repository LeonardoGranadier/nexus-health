package com.exemplo.agendamento.domain;

import com.exemplo.agendamento.exception.RegraDeNegocioException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BloqueioAgendaTest {

    private static final Instant AGORA = Instant.parse("2030-01-10T12:00:00Z");
    private static final Instant INICIO = Instant.parse("2030-01-15T17:00:00Z");
    private static final Instant FIM = Instant.parse("2030-01-15T21:00:00Z");
    private static final Responsavel MEDICO = new Responsavel(301L, Papel.MEDICO);

    private static BloqueioAgenda criar(Instant inicio, Instant fim) {
        return BloqueioAgenda.criar(2L, TipoBloqueio.BLOQUEIO, inicio, fim, "Congresso médico", MEDICO, AGORA);
    }

    @Test
    void criaComDadosEResponsavel() {
        BloqueioAgenda bloqueio = BloqueioAgenda.criar(2L, TipoBloqueio.FERIAS, INICIO, FIM, "Férias fictícias",
                MEDICO, AGORA);

        assertThat(bloqueio.getId()).isNull();
        assertThat(bloqueio.getMedicoId()).isEqualTo(2L);
        assertThat(bloqueio.getTipo()).isEqualTo(TipoBloqueio.FERIAS);
        assertThat(bloqueio.getInicio()).isEqualTo(INICIO);
        assertThat(bloqueio.getFim()).isEqualTo(FIM);
        assertThat(bloqueio.getMotivo()).isEqualTo("Férias fictícias");
        assertThat(bloqueio.getCriadoPorId()).isEqualTo(301L);
        assertThat(bloqueio.getCriadoPorPapel()).isEqualTo(Papel.MEDICO);
        assertThat(bloqueio.getCriadoEm()).isEqualTo(AGORA);
    }

    @Test
    void fimPrecisaSerPosteriorAoInicio() {
        assertThatThrownBy(() -> criar(INICIO, INICIO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("O fim do período deve ser posterior ao início");
        assertThatThrownBy(() -> criar(FIM, INICIO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("O fim do período deve ser posterior ao início");
    }

    @Test
    void periodoQueJaTerminouEhRecusado() {
        assertThatThrownBy(() -> criar(AGORA.minusSeconds(7200), AGORA))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("Não é permitido bloquear um período que já terminou");
    }

    @Test
    void periodoQueJaComecouMasNaoTerminouEhAceito() {
        BloqueioAgenda bloqueio = criar(AGORA.minusSeconds(3600), AGORA.plusSeconds(3600));

        assertThat(bloqueio.getInicio()).isEqualTo(AGORA.minusSeconds(3600));
    }

    @Test
    void duracaoMaximaDe366Dias() {
        assertThat(criar(INICIO, INICIO.plus(Duration.ofDays(366))).getFim()).isEqualTo(INICIO.plus(Duration.ofDays(366)));
        assertThatThrownBy(() -> criar(INICIO, INICIO.plus(Duration.ofDays(366)).plusSeconds(60)))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("O período pode ter no máximo 366 dias");
    }

    @Test
    void cruzaUsaIntervaloSemiAberto() {
        BloqueioAgenda bloqueio = criar(INICIO, FIM);

        assertThat(bloqueio.cruza(INICIO, INICIO.plusSeconds(1800))).isTrue();
        assertThat(bloqueio.cruza(INICIO.minusSeconds(900), INICIO.plusSeconds(900))).isTrue();
        assertThat(bloqueio.cruza(FIM.minusSeconds(900), FIM.plusSeconds(900))).isTrue();
        assertThat(bloqueio.cruza(INICIO.minusSeconds(3600), FIM.plusSeconds(3600))).isTrue();
        // encostado antes ou depois não cruza
        assertThat(bloqueio.cruza(INICIO.minusSeconds(1800), INICIO)).isFalse();
        assertThat(bloqueio.cruza(FIM, FIM.plusSeconds(1800))).isFalse();
    }
}
