package com.exemplo.agendamento.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.EnumSet;
import java.util.Set;

import static com.exemplo.agendamento.domain.StatusAtendimento.AGENDADO;
import static com.exemplo.agendamento.domain.StatusAtendimento.AGUARDANDO;
import static com.exemplo.agendamento.domain.StatusAtendimento.CANCELADO;
import static com.exemplo.agendamento.domain.StatusAtendimento.CHAMADO;
import static com.exemplo.agendamento.domain.StatusAtendimento.EM_ATENDIMENTO;
import static com.exemplo.agendamento.domain.StatusAtendimento.FINALIZADO;
import static com.exemplo.agendamento.domain.StatusAtendimento.NAO_COMPARECEU;
import static org.assertj.core.api.Assertions.assertThat;

class StatusAtendimentoTest {

    @Test
    void transicoesPermitidas() {
        assertThat(destinos(AGENDADO)).containsExactly(AGUARDANDO);
        assertThat(destinos(AGUARDANDO)).containsExactlyInAnyOrder(CHAMADO, CANCELADO);
        assertThat(destinos(CHAMADO)).containsExactlyInAnyOrder(EM_ATENDIMENTO, NAO_COMPARECEU, CANCELADO);
        assertThat(destinos(EM_ATENDIMENTO)).containsExactly(FINALIZADO);
    }

    @ParameterizedTest
    @EnumSource(value = StatusAtendimento.class, names = {"FINALIZADO", "NAO_COMPARECEU", "CANCELADO"})
    void statusEncerradosNaoMudamMais(StatusAtendimento encerrado) {
        assertThat(encerrado.isEncerrado()).isTrue();
        assertThat(destinos(encerrado)).isEmpty();
        assertThat(StatusAtendimento.ATIVOS).doesNotContain(encerrado);
    }

    @Test
    void ativosSaoOsQueAindaEstaoNaFila() {
        assertThat(StatusAtendimento.ATIVOS).containsExactlyInAnyOrder(AGUARDANDO, CHAMADO, EM_ATENDIMENTO);
        StatusAtendimento.ATIVOS.forEach(s -> assertThat(s.isEncerrado()).isFalse());
    }

    @Test
    void agendadoSoSaiPeloCheckinENaoEstaNaFilaAtivaNemEncerrado() {
        assertThat(AGENDADO.isEncerrado()).isFalse();
        assertThat(StatusAtendimento.ATIVOS).doesNotContain(AGENDADO);
        assertThat(StatusAtendimento.ENCERRADOS).containsExactlyInAnyOrder(FINALIZADO, NAO_COMPARECEU, CANCELADO);
        for (StatusAtendimento origem : StatusAtendimento.values()) {
            assertThat(origem.podeIrPara(AGENDADO)).as(origem + " → AGENDADO").isFalse();
        }
    }

    private static Set<StatusAtendimento> destinos(StatusAtendimento origem) {
        Set<StatusAtendimento> destinos = EnumSet.noneOf(StatusAtendimento.class);
        for (StatusAtendimento destino : StatusAtendimento.values()) {
            if (origem.podeIrPara(destino)) {
                destinos.add(destino);
            }
        }
        return destinos;
    }
}
