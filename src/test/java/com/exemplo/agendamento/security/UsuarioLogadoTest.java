package com.exemplo.agendamento.security;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.Responsavel;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UsuarioLogadoTest {

    private static final Long PACIENTE_ID = 1L;
    private static final Long OUTRO_PACIENTE_ID = 5L;
    private static final Long MEDICO_ID = 2L;
    private static final Long OUTRO_MEDICO_ID = 9L;

    private final UsuarioLogado admin = new UsuarioLogado(10L, Papel.ADMIN, null, null, UUID.randomUUID());
    private final UsuarioLogado recepcao = new UsuarioLogado(20L, Papel.RECEPCAO, null, null, UUID.randomUUID());
    private final UsuarioLogado paciente =
            new UsuarioLogado(30L, Papel.PACIENTE, PACIENTE_ID, null, UUID.randomUUID());
    private final UsuarioLogado medico = new UsuarioLogado(40L, Papel.MEDICO, null, MEDICO_ID, UUID.randomUUID());

    @Test
    void classificaPapeis() {
        assertThat(admin.ehEquipe()).isTrue();
        assertThat(recepcao.ehEquipe()).isTrue();
        assertThat(paciente.ehEquipe()).isFalse();
        assertThat(medico.ehEquipe()).isFalse();
        assertThat(paciente.ehPaciente()).isTrue();
        assertThat(medico.ehPaciente()).isFalse();
        assertThat(medico.ehMedico()).isTrue();
        assertThat(admin.ehMedico()).isFalse();
    }

    @Test
    void equipeAcessaQualquerPacienteEConsulta() {
        for (UsuarioLogado equipe : new UsuarioLogado[]{admin, recepcao}) {
            assertThat(equipe.podeAcessarPaciente(PACIENTE_ID)).isTrue();
            assertThat(equipe.podeAcessarPaciente(OUTRO_PACIENTE_ID)).isTrue();
            assertThat(equipe.podeAcessarConsulta(OUTRO_MEDICO_ID, OUTRO_PACIENTE_ID)).isTrue();
            assertThat(equipe.podeAlterarConsulta(OUTRO_PACIENTE_ID)).isTrue();
        }
    }

    @Test
    void pacienteSoAcessaEAlteraOsProprios() {
        assertThat(paciente.podeAcessarPaciente(PACIENTE_ID)).isTrue();
        assertThat(paciente.podeAcessarPaciente(OUTRO_PACIENTE_ID)).isFalse();

        assertThat(paciente.podeAcessarConsulta(MEDICO_ID, PACIENTE_ID)).isTrue();
        assertThat(paciente.podeAcessarConsulta(OUTRO_MEDICO_ID, PACIENTE_ID)).isTrue();
        assertThat(paciente.podeAcessarConsulta(MEDICO_ID, OUTRO_PACIENTE_ID)).isFalse();

        assertThat(paciente.podeAlterarConsulta(PACIENTE_ID)).isTrue();
        assertThat(paciente.podeAlterarConsulta(OUTRO_PACIENTE_ID)).isFalse();
    }

    @Test
    void medicoSoVeAPropriaAgendaENaoAltera() {
        assertThat(medico.podeAcessarPaciente(PACIENTE_ID)).isFalse();

        assertThat(medico.podeAcessarConsulta(MEDICO_ID, PACIENTE_ID)).isTrue();
        assertThat(medico.podeAcessarConsulta(MEDICO_ID, OUTRO_PACIENTE_ID)).isTrue();
        assertThat(medico.podeAcessarConsulta(OUTRO_MEDICO_ID, PACIENTE_ID)).isFalse();

        assertThat(medico.podeAlterarConsulta(PACIENTE_ID)).isFalse();
    }

    @Test
    void pacienteComMesmoNumeroDeIdDoMedicoNaoGanhaAcessoAAgenda() {
        // o id do paciente não pode ser confundido com o id do médico
        UsuarioLogado pacienteDois = new UsuarioLogado(31L, Papel.PACIENTE, MEDICO_ID, null, UUID.randomUUID());

        assertThat(pacienteDois.podeAcessarConsulta(MEDICO_ID, PACIENTE_ID)).isFalse();
    }

    @Test
    void exigirAcessoAoPacienteResponde404ParaPacienteAlheio() {
        assertThatCode(() -> paciente.exigirAcessoAoPaciente(PACIENTE_ID)).doesNotThrowAnyException();
        assertThatCode(() -> recepcao.exigirAcessoAoPaciente(OUTRO_PACIENTE_ID)).doesNotThrowAnyException();
        assertThatThrownBy(() -> paciente.exigirAcessoAoPaciente(OUTRO_PACIENTE_ID))
                .isInstanceOf(RecursoNaoEncontradoException.class);
        assertThatThrownBy(() -> medico.exigirAcessoAoPaciente(PACIENTE_ID))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    @Test
    void comoResponsavelUsaIdEPapel() {
        assertThat(medico.comoResponsavel()).isEqualTo(new Responsavel(40L, Papel.MEDICO));
    }

    @Test
    void exigeIdEPapel() {
        assertThatThrownBy(() -> new UsuarioLogado(null, Papel.ADMIN, null, null, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new UsuarioLogado(1L, null, null, null, null))
                .isInstanceOf(NullPointerException.class);
    }
}
