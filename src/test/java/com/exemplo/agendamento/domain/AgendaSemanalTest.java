package com.exemplo.agendamento.domain;

import com.exemplo.agendamento.exception.RegraDeNegocioException;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AgendaSemanalTest {

    private static final Long MEDICO_ID = 2L;

    private static HorarioAtendimento horario(DiaDaSemana dia, String inicio, String fim) {
        return new HorarioAtendimento(MEDICO_ID, dia, LocalTime.parse(inicio), LocalTime.parse(fim));
    }

    private static IntervaloAtendimento intervalo(DiaDaSemana dia, String inicio, String fim, TipoIntervalo tipo) {
        return new IntervaloAtendimento(MEDICO_ID, dia, LocalTime.parse(inicio), LocalTime.parse(fim), tipo);
    }

    @Test
    void agendaValidaComManhaETardeEIntervalosNaoLancaExcecao() {
        List<HorarioAtendimento> horarios = List.of(
                horario(DiaDaSemana.SEGUNDA, "08:00", "12:00"),
                horario(DiaDaSemana.SEGUNDA, "13:00", "18:00"),
                horario(DiaDaSemana.TERCA, "08:00", "18:00"));
        List<IntervaloAtendimento> intervalos = List.of(
                intervalo(DiaDaSemana.TERCA, "12:00", "13:00", TipoIntervalo.ALMOCO),
                intervalo(DiaDaSemana.SEGUNDA, "10:00", "10:15", TipoIntervalo.DESCANSO));

        assertThatCode(() -> AgendaSemanal.validar(horarios, intervalos)).doesNotThrowAnyException();
    }

    @Test
    void agendaVaziaEhValida() {
        // lista vazia: o médico não atende em nenhum dia
        assertThatCode(() -> AgendaSemanal.validar(List.of(), List.of())).doesNotThrowAnyException();
    }

    @Test
    void periodosEncostadosNoMesmoDiaNaoSeSobrepoem() {
        // fim exclusivo: 08:00–12:00 e 12:00–18:00 não se sobrepõem
        assertThatCode(() -> AgendaSemanal.validar(List.of(
                horario(DiaDaSemana.QUARTA, "08:00", "12:00"),
                horario(DiaDaSemana.QUARTA, "12:00", "18:00")), List.of())).doesNotThrowAnyException();
    }

    @Test
    void mesmoHorarioEmDiasDiferentesNaoEhSobreposicao() {
        assertThatCode(() -> AgendaSemanal.validar(List.of(
                horario(DiaDaSemana.SEGUNDA, "08:00", "12:00"),
                horario(DiaDaSemana.TERCA, "08:00", "12:00")), List.of())).doesNotThrowAnyException();
    }

    @Test
    void horarioComSegundosEhRecusado() {
        assertThatThrownBy(() -> AgendaSemanal.validar(
                List.of(horario(DiaDaSemana.SEGUNDA, "08:00:30", "12:00")), List.of()))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("minuto exato");
        assertThatThrownBy(() -> AgendaSemanal.validar(
                List.of(new HorarioAtendimento(MEDICO_ID, DiaDaSemana.SEGUNDA, LocalTime.of(8, 0),
                        LocalTime.of(12, 0, 0, 1))), List.of()))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("minuto exato");
    }

    @Test
    void intervaloComSegundosEhRecusado() {
        assertThatThrownBy(() -> AgendaSemanal.validar(
                List.of(horario(DiaDaSemana.SEGUNDA, "08:00", "18:00")),
                List.of(intervalo(DiaDaSemana.SEGUNDA, "12:00", "12:59:59", TipoIntervalo.ALMOCO))))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("intervalo de almoço")
                .hasMessageContaining("minuto exato");
    }

    @Test
    void fimIgualOuAnteriorAoInicioEhRecusado() {
        assertThatThrownBy(() -> AgendaSemanal.validar(
                List.of(horario(DiaDaSemana.SEGUNDA, "12:00", "12:00")), List.of()))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("deve terminar depois de começar");
        assertThatThrownBy(() -> AgendaSemanal.validar(
                List.of(horario(DiaDaSemana.SEGUNDA, "18:00", "08:00")), List.of()))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("deve terminar depois de começar");
    }

    @Test
    void intervaloComFimAnteriorAoInicioEhRecusado() {
        assertThatThrownBy(() -> AgendaSemanal.validar(
                List.of(horario(DiaDaSemana.SEGUNDA, "08:00", "18:00")),
                List.of(intervalo(DiaDaSemana.SEGUNDA, "13:00", "12:00", TipoIntervalo.DESCANSO))))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("intervalo de descanso")
                .hasMessageContaining("deve terminar depois de começar");
    }

    @Test
    void periodoMenorQueUmaConsultaEhRecusado() {
        assertThatThrownBy(() -> AgendaSemanal.validar(
                List.of(horario(DiaDaSemana.SEXTA, "08:00", "08:29")), List.of()))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("não comporta uma consulta de 30 minutos");
    }

    @Test
    void periodoDeExatos30MinutosEhAceito() {
        assertThatCode(() -> AgendaSemanal.validar(
                List.of(horario(DiaDaSemana.SEXTA, "08:00", "08:30")), List.of())).doesNotThrowAnyException();
    }

    @Test
    void intervaloForaDoHorarioDeAtendimentoEhRecusado() {
        List<HorarioAtendimento> horarios = List.of(horario(DiaDaSemana.SEGUNDA, "08:00", "12:00"));

        // passa do fim do período
        assertThatThrownBy(() -> AgendaSemanal.validar(horarios,
                List.of(intervalo(DiaDaSemana.SEGUNDA, "11:30", "12:30", TipoIntervalo.ALMOCO))))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("precisa estar dentro de um horário de atendimento");
        // começa antes do início do período
        assertThatThrownBy(() -> AgendaSemanal.validar(horarios,
                List.of(intervalo(DiaDaSemana.SEGUNDA, "07:30", "08:30", TipoIntervalo.DESCANSO))))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("precisa estar dentro de um horário de atendimento");
    }

    @Test
    void intervaloEmOutroDiaDaSemanaEhRecusado() {
        assertThatThrownBy(() -> AgendaSemanal.validar(
                List.of(horario(DiaDaSemana.SEGUNDA, "08:00", "18:00")),
                List.of(intervalo(DiaDaSemana.TERCA, "12:00", "13:00", TipoIntervalo.ALMOCO))))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("precisa estar dentro de um horário de atendimento");
    }

    @Test
    void intervaloQueAtravessaDoisPeriodosEncostadosEhRecusado() {
        // precisa caber inteiro em um único período
        assertThatThrownBy(() -> AgendaSemanal.validar(
                List.of(horario(DiaDaSemana.SEGUNDA, "08:00", "12:00"),
                        horario(DiaDaSemana.SEGUNDA, "12:00", "18:00")),
                List.of(intervalo(DiaDaSemana.SEGUNDA, "11:30", "12:30", TipoIntervalo.ALMOCO))))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("precisa estar dentro de um horário de atendimento");
    }

    @Test
    void horariosSobrepostosNoMesmoDiaSaoRecusados() {
        assertThatThrownBy(() -> AgendaSemanal.validar(List.of(
                horario(DiaDaSemana.SEGUNDA, "13:00", "18:00"),
                horario(DiaDaSemana.SEGUNDA, "08:00", "13:30")), List.of()))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("horários de atendimento")
                .hasMessageContaining("se sobrepõem");
    }

    @Test
    void horarioContidoEmOutroNoMesmoDiaEhRecusado() {
        assertThatThrownBy(() -> AgendaSemanal.validar(List.of(
                horario(DiaDaSemana.QUINTA, "08:00", "18:00"),
                horario(DiaDaSemana.QUINTA, "10:00", "11:00")), List.of()))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("se sobrepõem");
    }

    @Test
    void intervalosSobrepostosNoMesmoDiaSaoRecusados() {
        assertThatThrownBy(() -> AgendaSemanal.validar(
                List.of(horario(DiaDaSemana.SEGUNDA, "08:00", "18:00")),
                List.of(intervalo(DiaDaSemana.SEGUNDA, "12:00", "13:00", TipoIntervalo.ALMOCO),
                        intervalo(DiaDaSemana.SEGUNDA, "12:45", "13:15", TipoIntervalo.DESCANSO))))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("intervalos")
                .hasMessageContaining("se sobrepõem");
    }
}
