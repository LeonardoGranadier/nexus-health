package com.exemplo.agendamento.security;

import com.exemplo.agendamento.domain.Papel;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Quem pode gerenciar a agenda de disponibilidade (horários, intervalos, bloqueios e férias) de um médico. */
class UsuarioLogadoAgendaTest {

    private static final Long MEDICO_ID = 2L;
    private static final Long OUTRO_MEDICO_ID = 9L;

    private final UsuarioLogado admin = new UsuarioLogado(10L, Papel.ADMIN, null, null, UUID.randomUUID());
    private final UsuarioLogado recepcao = new UsuarioLogado(20L, Papel.RECEPCAO, null, null, UUID.randomUUID());
    private final UsuarioLogado medico = new UsuarioLogado(40L, Papel.MEDICO, null, MEDICO_ID, UUID.randomUUID());

    @Test
    void equipeGerenciaAgendaDeQualquerMedico() {
        assertThat(admin.podeGerenciarAgendaDoMedico(MEDICO_ID)).isTrue();
        assertThat(admin.podeGerenciarAgendaDoMedico(OUTRO_MEDICO_ID)).isTrue();
        assertThat(recepcao.podeGerenciarAgendaDoMedico(MEDICO_ID)).isTrue();
        assertThat(recepcao.podeGerenciarAgendaDoMedico(OUTRO_MEDICO_ID)).isTrue();
    }

    @Test
    void medicoGerenciaSomenteAPropriaAgenda() {
        assertThat(medico.podeGerenciarAgendaDoMedico(MEDICO_ID)).isTrue();
        assertThat(medico.podeGerenciarAgendaDoMedico(OUTRO_MEDICO_ID)).isFalse();
    }

    @Test
    void medicoSemVinculoNaoGerenciaAgenda() {
        UsuarioLogado medicoSemVinculo = new UsuarioLogado(41L, Papel.MEDICO, null, null, UUID.randomUUID());

        assertThat(medicoSemVinculo.podeGerenciarAgendaDoMedico(MEDICO_ID)).isFalse();
    }

    @Test
    void pacienteNuncaGerenciaAgenda() {
        UsuarioLogado paciente = new UsuarioLogado(30L, Papel.PACIENTE, 1L, null, UUID.randomUUID());

        assertThat(paciente.podeGerenciarAgendaDoMedico(MEDICO_ID)).isFalse();
        assertThat(paciente.podeGerenciarAgendaDoMedico(1L)).isFalse();
    }

    @Test
    void pacienteComMedicoIdPreenchidoNaoGanhaAcesso() {
        // vínculo de médico só vale para o papel MEDICO
        UsuarioLogado pacienteEstranho = new UsuarioLogado(31L, Papel.PACIENTE, 1L, MEDICO_ID, UUID.randomUUID());

        assertThat(pacienteEstranho.podeGerenciarAgendaDoMedico(MEDICO_ID)).isFalse();
    }
}
