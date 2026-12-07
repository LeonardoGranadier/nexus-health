package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.DiaDaSemana;
import com.exemplo.agendamento.domain.Disponibilidade;
import com.exemplo.agendamento.domain.Especialidade;
import com.exemplo.agendamento.domain.HorarioAtendimento;
import com.exemplo.agendamento.domain.IntervaloAtendimento;
import com.exemplo.agendamento.domain.Medico;
import com.exemplo.agendamento.domain.TipoIntervalo;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.TravaDosFeriados;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VerificadorDeDisponibilidadeTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final Instant CRIADO_EM = Instant.parse("2029-12-01T12:00:00Z");

    @Mock
    private CarregadorDeDisponibilidade carregador;
    @Mock
    private TravaDosFeriados travaDosFeriados;

    private VerificadorDeDisponibilidade verificador;
    private Medico medico;

    @BeforeEach
    void setUp() {
        verificador = new VerificadorDeDisponibilidade(carregador, travaDosFeriados);
        medico = new Medico("Médico Fictício", "1234/SP", Especialidade.CLINICA_GERAL, "m@exemplo.com", CRIADO_EM);
        ReflectionTestUtils.setField(medico, "id", 2L);
    }

    private static Instant em(String dataHoraLocal) {
        return LocalDateTime.parse(dataHoraLocal).atZone(ZONA).toInstant();
    }

    /** Segunda-feira 08:00–12:00 com almoço fictício 11:00–12:00; 15/01/2030 (terça) é feriado. */
    private static Disponibilidade disponibilidade() {
        return new Disponibilidade(ZONA,
                List.of(new HorarioAtendimento(2L, DiaDaSemana.SEGUNDA, LocalTime.of(8, 0), LocalTime.of(12, 0)),
                        new HorarioAtendimento(2L, DiaDaSemana.TERCA, LocalTime.of(8, 0), LocalTime.of(12, 0))),
                List.of(new IntervaloAtendimento(2L, DiaDaSemana.SEGUNDA, LocalTime.of(11, 0), LocalTime.of(12, 0),
                        TipoIntervalo.ALMOCO)),
                List.of(),
                Map.of(LocalDate.of(2030, 1, 15), "Feriado municipal fictício"));
    }

    @Test
    void medicoSemAgendaConfiguradaNaoTemRestricaoNemPegaTrava() {
        assertThatCode(() -> verificador.exigirDisponivel(medico, em("2030-01-14T03:00"), em("2030-01-14T03:30")))
                .doesNotThrowAnyException();

        verifyNoInteractions(carregador, travaDosFeriados);
    }

    @Test
    void horarioDisponivelPassaDepoisDePegarATravaCompartilhada() {
        medico.configurarAgenda();
        Instant inicio = em("2030-01-14T08:00");
        Instant fim = em("2030-01-14T08:30");
        when(carregador.carregar(2L, inicio, fim)).thenReturn(disponibilidade());

        assertThatCode(() -> verificador.exigirDisponivel(medico, inicio, fim)).doesNotThrowAnyException();

        InOrder ordem = inOrder(travaDosFeriados, carregador);
        ordem.verify(travaDosFeriados).compartilhada();
        ordem.verify(carregador).carregar(2L, inicio, fim);
        verify(travaDosFeriados, never()).exclusiva();
    }

    @Test
    void foraDoHorarioDeAtendimentoLanca422ComMotivo() {
        medico.configurarAgenda();
        Instant inicio = em("2030-01-14T13:00");
        Instant fim = em("2030-01-14T13:30");
        when(carregador.carregar(2L, inicio, fim)).thenReturn(disponibilidade());

        assertThatThrownBy(() -> verificador.exigirDisponivel(medico, inicio, fim))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("O horário está fora da disponibilidade do médico: fora do horário de atendimento");
        verify(travaDosFeriados).compartilhada();
    }

    @Test
    void intervaloDeAlmocoLanca422ComMotivo() {
        medico.configurarAgenda();
        Instant inicio = em("2030-01-14T11:00");
        Instant fim = em("2030-01-14T11:30");
        when(carregador.carregar(2L, inicio, fim)).thenReturn(disponibilidade());

        assertThatThrownBy(() -> verificador.exigirDisponivel(medico, inicio, fim))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("O horário está fora da disponibilidade do médico: intervalo de almoço");
    }

    @Test
    void feriadoLanca422ComADescricao() {
        medico.configurarAgenda();
        Instant inicio = em("2030-01-15T08:00");
        Instant fim = em("2030-01-15T08:30");
        when(carregador.carregar(2L, inicio, fim)).thenReturn(disponibilidade());

        assertThatThrownBy(() -> verificador.exigirDisponivel(medico, inicio, fim))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("O horário está fora da disponibilidade do médico: feriado (Feriado municipal fictício)");
    }
}
