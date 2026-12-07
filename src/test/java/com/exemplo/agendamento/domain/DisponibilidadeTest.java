package com.exemplo.agendamento.domain;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Datas fictícias em janeiro de 2030 (fuso America/Sao_Paulo, UTC-3): 14/01 é segunda-feira e 15/01, terça,
 * é um feriado fictício.
 */
class DisponibilidadeTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final Long MEDICO_ID = 2L;
    private static final Duration TRINTA_MINUTOS = Duration.ofMinutes(30);
    private static final LocalDate SEGUNDA = LocalDate.of(2030, 1, 14);
    private static final LocalDate TERCA_FERIADO = LocalDate.of(2030, 1, 15);
    private static final LocalDate QUARTA = LocalDate.of(2030, 1, 16);
    private static final Instant AGORA = Instant.parse("2030-01-10T12:00:00Z");
    private static final Responsavel RECEPCAO = new Responsavel(100L, Papel.RECEPCAO);
    private static final Map<LocalDate, String> FERIADOS = Map.of(TERCA_FERIADO, "Feriado fictício");

    /** Horário local em São Paulo convertido para instante. */
    private static Instant em(String dataHoraLocal) {
        return LocalDateTime.parse(dataHoraLocal).atZone(ZONA).toInstant();
    }

    private static HorarioAtendimento horario(DiaDaSemana dia, String inicio, String fim) {
        return new HorarioAtendimento(MEDICO_ID, dia, LocalTime.parse(inicio), LocalTime.parse(fim));
    }

    private static IntervaloAtendimento intervalo(DiaDaSemana dia, String inicio, String fim, TipoIntervalo tipo) {
        return new IntervaloAtendimento(MEDICO_ID, dia, LocalTime.parse(inicio), LocalTime.parse(fim), tipo);
    }

    private static BloqueioAgenda bloqueio(TipoBloqueio tipo, String inicioLocal, String fimLocal) {
        return BloqueioAgenda.criar(MEDICO_ID, tipo, em(inicioLocal), em(fimLocal), null, RECEPCAO, AGORA);
    }

    /** Segunda 08:00–12:00 (descanso 10:00–10:30) e 14:00–16:00; terça 08:00–12:00 (feriado no dia 15). */
    private static List<HorarioAtendimento> horariosPadrao() {
        // fora de ordem de propósito: a disponibilidade ordena por dia e início
        return List.of(
                horario(DiaDaSemana.SEGUNDA, "14:00", "16:00"),
                horario(DiaDaSemana.TERCA, "08:00", "12:00"),
                horario(DiaDaSemana.SEGUNDA, "08:00", "12:00"));
    }

    private static List<IntervaloAtendimento> intervalosPadrao() {
        return List.of(intervalo(DiaDaSemana.SEGUNDA, "10:00", "10:30", TipoIntervalo.DESCANSO));
    }

    private static Disponibilidade disponibilidade(List<BloqueioAgenda> bloqueios) {
        return new Disponibilidade(ZONA, horariosPadrao(), intervalosPadrao(), bloqueios, FERIADOS);
    }

    private static List<Instant> instantes(String... locais) {
        return java.util.Arrays.stream(locais).map(DisponibilidadeTest::em).toList();
    }

    // ---------- motivoDaIndisponibilidade ----------

    @Test
    void horarioDentroDoAtendimentoEstaDisponivel() {
        Disponibilidade d = disponibilidade(List.of());

        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T08:00"), em("2030-01-14T08:30"))).isEmpty();
        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T15:30"), em("2030-01-14T16:00"))).isEmpty();
    }

    @Test
    void horarioForaDaGradeMasDentroDoPeriodoEstaDisponivel() {
        // a grade de 30 min só vale para a listagem; o agendamento aceita qualquer minuto dentro do período
        assertThat(disponibilidade(List.of())
                .motivoDaIndisponibilidade(em("2030-01-14T08:10"), em("2030-01-14T08:40"))).isEmpty();
    }

    @Test
    void fimDoPeriodoEhExclusivo() {
        Disponibilidade d = disponibilidade(List.of());

        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T11:30"), em("2030-01-14T12:00"))).isEmpty();
        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T11:45"), em("2030-01-14T12:15")))
                .contains("fora do horário de atendimento");
    }

    @Test
    void horarioAntesDoInicioOuEntrePeriodosEstaForaDoAtendimento() {
        Disponibilidade d = disponibilidade(List.of());

        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T07:30"), em("2030-01-14T08:00")))
                .contains("fora do horário de atendimento");
        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T12:30"), em("2030-01-14T13:00")))
                .contains("fora do horário de atendimento");
    }

    @Test
    void diaSemAtendimentoEstaForaDoAtendimento() {
        assertThat(disponibilidade(List.of())
                .motivoDaIndisponibilidade(em("2030-01-16T08:00"), em("2030-01-16T08:30")))
                .contains("fora do horário de atendimento");
    }

    @Test
    void feriadoTornaODiaIndisponivelComADescricao() {
        assertThat(disponibilidade(List.of())
                .motivoDaIndisponibilidade(em("2030-01-15T08:00"), em("2030-01-15T08:30")))
                .contains("feriado (Feriado fictício)");
    }

    @Test
    void feriadoTemPrioridadeSobreBloqueio() {
        Disponibilidade d = disponibilidade(List.of(bloqueio(TipoBloqueio.BLOQUEIO,
                "2030-01-15T00:00", "2030-01-16T00:00")));

        assertThat(d.motivoDaIndisponibilidade(em("2030-01-15T08:00"), em("2030-01-15T08:30")))
                .contains("feriado (Feriado fictício)");
    }

    @Test
    void bloqueioQueCruzaOHorarioDeixaIndisponivel() {
        Disponibilidade d = disponibilidade(List.of(bloqueio(TipoBloqueio.BLOQUEIO,
                "2030-01-14T08:00", "2030-01-14T09:00")));

        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T08:45"), em("2030-01-14T09:15")))
                .contains("agenda bloqueada");
        // fim do bloqueio é exclusivo
        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T09:00"), em("2030-01-14T09:30"))).isEmpty();
    }

    @Test
    void feriasDeixamIndisponivel() {
        Disponibilidade d = disponibilidade(List.of(bloqueio(TipoBloqueio.FERIAS,
                "2030-01-14T00:00", "2030-01-15T00:00")));

        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T14:00"), em("2030-01-14T14:30")))
                .contains("médico em férias");
    }

    @Test
    void horarioQueAtravessaAMeiaNoiteNuncaEstaDisponivel() {
        Disponibilidade d = new Disponibilidade(ZONA,
                List.of(horario(DiaDaSemana.SEGUNDA, "20:00", "23:59"), horario(DiaDaSemana.TERCA, "00:00", "08:00")),
                List.of(), List.of(), Map.of());

        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T23:45"), em("2030-01-15T00:15")))
                .contains("fora do horário de atendimento");
        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T23:00"), em("2030-01-14T23:30"))).isEmpty();
    }

    @Test
    void intervaloDeDescansoOuAlmocoDeixaIndisponivel() {
        Disponibilidade d = new Disponibilidade(ZONA,
                List.of(horario(DiaDaSemana.SEGUNDA, "08:00", "18:00")),
                List.of(intervalo(DiaDaSemana.SEGUNDA, "12:00", "13:00", TipoIntervalo.ALMOCO),
                        intervalo(DiaDaSemana.SEGUNDA, "10:00", "10:15", TipoIntervalo.DESCANSO)),
                List.of(), Map.of());

        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T12:30"), em("2030-01-14T13:00")))
                .contains("intervalo de almoço");
        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T11:45"), em("2030-01-14T12:15")))
                .contains("intervalo de almoço");
        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T09:50"), em("2030-01-14T10:20")))
                .contains("intervalo de descanso");
        // encostado no fim do intervalo: livre
        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T13:00"), em("2030-01-14T13:30"))).isEmpty();
        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T11:30"), em("2030-01-14T12:00"))).isEmpty();
    }

    @Test
    void intervaloDeOutroDiaNaoAfeta() {
        Disponibilidade d = new Disponibilidade(ZONA,
                List.of(horario(DiaDaSemana.SEGUNDA, "08:00", "18:00"), horario(DiaDaSemana.TERCA, "08:00", "18:00")),
                List.of(intervalo(DiaDaSemana.TERCA, "12:00", "13:00", TipoIntervalo.ALMOCO)),
                List.of(), Map.of());

        assertThat(d.motivoDaIndisponibilidade(em("2030-01-14T12:00"), em("2030-01-14T12:30"))).isEmpty();
    }

    @Test
    void usaOFusoDaAplicacaoParaODiaEAHora() {
        // 11:00Z = 08:00 em São Paulo (segunda); em UTC seria fora do atendimento
        Disponibilidade d = disponibilidade(List.of());

        assertThat(d.motivoDaIndisponibilidade(Instant.parse("2030-01-14T11:00:00Z"),
                Instant.parse("2030-01-14T11:30:00Z"))).isEmpty();
        // 02:00Z de terça = 23:00 de segunda em São Paulo: não é o feriado de terça
        assertThat(d.motivoDaIndisponibilidade(Instant.parse("2030-01-15T02:00:00Z"),
                Instant.parse("2030-01-15T02:30:00Z"))).contains("fora do horário de atendimento");
    }

    // ---------- horariosLivres ----------

    @Test
    void listaGradeDe30MinutosAPartirDoInicioDeCadaPeriodoSemIntervalosNemFeriado() {
        List<Instant> livres = disponibilidade(List.of())
                .horariosLivres(SEGUNDA, QUARTA, TRINTA_MINUTOS, List.of(), AGORA);

        // segunda: sem 10:00 (descanso) e nada começando às 12:00/16:00 (fim exclusivo); terça é feriado;
        // quarta sem atendimento
        assertThat(livres).containsExactlyElementsOf(instantes(
                "2030-01-14T08:00", "2030-01-14T08:30", "2030-01-14T09:00", "2030-01-14T09:30",
                "2030-01-14T10:30", "2030-01-14T11:00", "2030-01-14T11:30",
                "2030-01-14T14:00", "2030-01-14T14:30", "2030-01-14T15:00", "2030-01-14T15:30"));
    }

    @Test
    void gradeComecaNoPrimeiroHorarioAlinhadoDoPeriodo() {
        Disponibilidade d = new Disponibilidade(ZONA,
                List.of(horario(DiaDaSemana.SEGUNDA, "08:15", "09:30")), List.of(), List.of(), Map.of());

        assertThat(d.horariosLivres(SEGUNDA, SEGUNDA, TRINTA_MINUTOS, List.of(), AGORA))
                .containsExactlyElementsOf(instantes("2030-01-14T08:30", "2030-01-14T09:00"));
    }

    @Test
    void intervaloMenorQueAConsultaDescartaOHorarioQueEleCruza() {
        Disponibilidade d = new Disponibilidade(ZONA,
                List.of(horario(DiaDaSemana.SEGUNDA, "08:00", "10:00")),
                List.of(intervalo(DiaDaSemana.SEGUNDA, "08:40", "08:50", TipoIntervalo.DESCANSO)),
                List.of(), Map.of());

        assertThat(d.horariosLivres(SEGUNDA, SEGUNDA, TRINTA_MINUTOS, List.of(), AGORA))
                .containsExactlyElementsOf(instantes("2030-01-14T08:00", "2030-01-14T09:00", "2030-01-14T09:30"));
    }

    @Test
    void periodoQueTerminaPertoDaMeiaNoiteNaoDaAVolta() {
        Disponibilidade d = new Disponibilidade(ZONA,
                List.of(horario(DiaDaSemana.SEGUNDA, "23:00", "23:59")), List.of(), List.of(), Map.of());

        assertThat(d.horariosLivres(SEGUNDA, SEGUNDA, TRINTA_MINUTOS, List.of(), AGORA))
                .containsExactlyElementsOf(instantes("2030-01-14T23:00"));
    }

    @Test
    void descartaHorariosOcupadosPorConsultas() {
        List<IntervaloOcupado> ocupados = List.of(
                new IntervaloOcupado(7L, em("2030-01-14T08:30"), em("2030-01-14T09:00")),
                // consulta fora da grade ocupa os dois horários que cruza
                new IntervaloOcupado(8L, em("2030-01-14T14:15"), em("2030-01-14T14:45")));

        List<Instant> livres = disponibilidade(List.of())
                .horariosLivres(SEGUNDA, SEGUNDA, TRINTA_MINUTOS, ocupados, AGORA);

        assertThat(livres).doesNotContainAnyElementsOf(instantes(
                "2030-01-14T08:30", "2030-01-14T14:00", "2030-01-14T14:30"));
        assertThat(livres).contains(em("2030-01-14T08:00"), em("2030-01-14T09:00"), em("2030-01-14T15:00"));
        assertThat(livres).hasSize(8);
    }

    @Test
    void descartaHorariosBloqueadosEFerias() {
        Disponibilidade d = disponibilidade(List.of(
                bloqueio(TipoBloqueio.BLOQUEIO, "2030-01-14T14:00", "2030-01-14T15:00"),
                bloqueio(TipoBloqueio.FERIAS, "2030-01-21T00:00", "2030-01-22T00:00")));

        List<Instant> livres = d.horariosLivres(SEGUNDA, LocalDate.of(2030, 1, 22), TRINTA_MINUTOS, List.of(), AGORA);

        assertThat(livres).doesNotContain(em("2030-01-14T14:00"), em("2030-01-14T14:30"));
        assertThat(livres).contains(em("2030-01-14T15:00"), em("2030-01-14T15:30"));
        // segunda 21/01 inteira em férias; terça 22/01 continua atendendo
        assertThat(livres).noneMatch(i -> LocalDate.ofInstant(i, ZONA).equals(LocalDate.of(2030, 1, 21)));
        assertThat(livres).contains(em("2030-01-22T08:00"));
    }

    @Test
    void descartaHorariosQueJaPassaram() {
        Instant agora = em("2030-01-14T09:00");

        List<Instant> livres = disponibilidade(List.of())
                .horariosLivres(SEGUNDA, SEGUNDA, TRINTA_MINUTOS, List.of(), agora);

        // o horário que começa exatamente agora também é descartado
        assertThat(livres).first().isEqualTo(em("2030-01-14T09:30"));
        assertThat(livres).doesNotContain(em("2030-01-14T08:00"), em("2030-01-14T08:30"), em("2030-01-14T09:00"));
    }

    @Test
    void percorreTodosOsDiasDoPeriodoInclusive() {
        // 14/01 e 21/01 são segundas; 15/01 é feriado; as demais terças (22/01) atendem
        List<Instant> livres = disponibilidade(List.of())
                .horariosLivres(SEGUNDA, LocalDate.of(2030, 1, 22), TRINTA_MINUTOS, List.of(), AGORA);

        assertThat(livres).hasSize(11 + 11 + 8);
        assertThat(livres).last().isEqualTo(em("2030-01-22T11:30"));
    }

    @Test
    void periodoInvertidoNaoTemHorarios() {
        assertThat(disponibilidade(List.of())
                .horariosLivres(QUARTA, SEGUNDA, TRINTA_MINUTOS, List.of(), AGORA)).isEmpty();
    }
}
