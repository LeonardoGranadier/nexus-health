package com.exemplo.agendamento.domain;

import com.exemplo.agendamento.exception.RegraDeNegocioException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.*;

class RegistroProntuarioTest {
    private static final Instant AGORA = Instant.parse("2030-01-10T12:00:00Z");
    private static final Responsavel MEDICO = new Responsavel(9L, Papel.MEDICO);

    private static Atendimento atendimento() {
        Paciente paciente = new Paciente("Paciente fictício", "52998224725", "p@exemplo.com", null,
                LocalDate.of(1990, 1, 1), AGORA.minusSeconds(86400));
        ReflectionTestUtils.setField(paciente, "id", 1L);
        Medico medico = new Medico("Médico fictício", "1234/SP", Especialidade.CLINICA_GERAL,
                "m@exemplo.com", AGORA.minusSeconds(86400));
        ReflectionTestUtils.setField(medico, "id", 2L);
        Consulta consulta = Consulta.agendar(paciente, medico, AGORA.plusSeconds(600), AGORA);
        Atendimento atendimento = Atendimento.checkin(consulta, AGORA, MEDICO);
        ReflectionTestUtils.setField(atendimento, "id", 3L);
        return atendimento;
    }

    private static RegistroProntuario registro(Atendimento atendimento) {
        return RegistroProntuario.evolucao(atendimento, 9L, AGORA, null, null, null, null, null,
                "Evolução fictícia", null);
    }

    @Test
    void exigeAtendimentoEmAndamento() {
        assertThatThrownBy(() -> registro(atendimento())).isInstanceOf(RegraDeNegocioException.class);
    }

    @Test
    void adendoMantemOriginalEAutoria() {
        Atendimento atendimento = atendimento();
        atendimento.chamar(AGORA, MEDICO);
        atendimento.iniciar(AGORA, MEDICO);
        RegistroProntuario original = registro(atendimento);
        ReflectionTestUtils.setField(original, "id", 10L);
        RegistroProntuario adendo = original.adendo("Correção fictícia", AGORA.plusSeconds(1));
        assertThat(adendo.getTipo()).isEqualTo(TipoRegistroProntuario.ADENDO);
        assertThat(adendo.getRegistroOriginalId()).isEqualTo(10L);
        assertThat(adendo.getAutorId()).isEqualTo(9L);
        assertThat(adendo.getPacienteId()).isEqualTo(1L);
        assertThat(adendo.getAtendimentoId()).isEqualTo(3L);
        assertThat(original.getEvolucao()).isEqualTo("Evolução fictícia");
        assertThatThrownBy(() -> adendo.adendo("Outro", AGORA)).isInstanceOf(RegraDeNegocioException.class);
    }
}
