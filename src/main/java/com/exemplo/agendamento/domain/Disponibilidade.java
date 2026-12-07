package com.exemplo.agendamento.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Disponibilidade de um médico num período, calculada em memória a partir da agenda semanal (horas locais no fuso
 * da aplicação), dos bloqueios/férias e dos feriados carregados para esse período.
 * <p>
 * Um horário [inicio, fim) está disponível quando cabe inteiro num período de atendimento do dia, no mesmo dia,
 * não cruza intervalo de almoço/descanso nem bloqueio/férias e não cai em feriado.
 */
public final class Disponibilidade {

    private final ZoneId zona;
    private final List<HorarioAtendimento> horarios;
    private final List<IntervaloAtendimento> intervalos;
    private final List<BloqueioAgenda> bloqueios;
    private final Map<LocalDate, String> feriados;

    public Disponibilidade(ZoneId zona, Collection<HorarioAtendimento> horarios,
                           Collection<IntervaloAtendimento> intervalos, Collection<BloqueioAgenda> bloqueios,
                           Map<LocalDate, String> feriados) {
        this.zona = zona;
        this.horarios = horarios.stream()
                .sorted(Comparator.comparing(HorarioAtendimento::getDiaSemana)
                        .thenComparing(HorarioAtendimento::getInicio))
                .toList();
        this.intervalos = List.copyOf(intervalos);
        this.bloqueios = List.copyOf(bloqueios);
        this.feriados = Map.copyOf(feriados);
    }

    /** Motivo pelo qual [inicio, fim) não está disponível; vazio se estiver. */
    public Optional<String> motivoDaIndisponibilidade(Instant inicio, Instant fim) {
        LocalDateTime localInicio = LocalDateTime.ofInstant(inicio, zona);
        LocalDateTime localFim = LocalDateTime.ofInstant(fim, zona);
        LocalDate data = localInicio.toLocalDate();

        String feriado = feriados.get(data);
        if (feriado != null) {
            return Optional.of("feriado (" + feriado + ")");
        }
        Optional<BloqueioAgenda> bloqueio = bloqueios.stream().filter(b -> b.cruza(inicio, fim)).findFirst();
        if (bloqueio.isPresent()) {
            return Optional.of(bloqueio.get().getTipo().descricao());
        }
        // a agenda é por dia: um horário que atravessa a meia-noite nunca cabe num período de atendimento
        if (!localFim.toLocalDate().equals(data)) {
            return Optional.of("fora do horário de atendimento");
        }
        DiaDaSemana dia = DiaDaSemana.de(data.getDayOfWeek());
        LocalTime horaInicio = localInicio.toLocalTime();
        LocalTime horaFim = localFim.toLocalTime();
        boolean dentroDoAtendimento = horarios.stream().anyMatch(h -> h.getDiaSemana() == dia
                && !horaInicio.isBefore(h.getInicio()) && !horaFim.isAfter(h.getFim()));
        if (!dentroDoAtendimento) {
            return Optional.of("fora do horário de atendimento");
        }
        return intervaloQueCruza(dia, horaInicio, horaFim).map(i -> i.getTipo().descricao());
    }

    /**
     * Inícios livres entre as datas (inclusive), numa grade de {@code duracao} contada a partir do início de cada
     * período de atendimento. Descarta o que já passou, os intervalos, bloqueios, feriados e os horários ocupados.
     */
    public List<Instant> horariosLivres(LocalDate de, LocalDate ate, Duration duracao,
                                        Collection<IntervaloOcupado> ocupados, Instant agora) {
        int minutosDaConsulta = (int) duracao.toMinutes();
        List<Instant> livres = new ArrayList<>();
        for (LocalDate data = de; !data.isAfter(ate); data = data.plusDays(1)) {
            if (feriados.containsKey(data)) {
                continue;
            }
            DiaDaSemana dia = DiaDaSemana.de(data.getDayOfWeek());
            for (HorarioAtendimento periodo : horarios) {
                if (periodo.getDiaSemana() != dia) {
                    continue;
                }
                int fimDoPeriodo = minutoDoDia(periodo.getFim());
                // contagem em minutos do dia: somar a LocalTime daria a volta na meia-noite
                for (int minuto = ((minutoDoDia(periodo.getInicio()) + minutosDaConsulta - 1)
                        / minutosDaConsulta) * minutosDaConsulta;
                     minuto + minutosDaConsulta <= fimDoPeriodo; minuto += minutosDaConsulta) {
                    LocalTime horaInicio = LocalTime.ofSecondOfDay(minuto * 60L);
                    LocalTime horaFim = horaInicio.plusMinutes(minutosDaConsulta);
                    if (intervaloQueCruza(dia, horaInicio, horaFim).isPresent()) {
                        continue;
                    }
                    Instant inicio = data.atTime(horaInicio).atZone(zona).toInstant();
                    Instant fim = inicio.plus(duracao);
                    if (inicio.isAfter(agora)
                            && bloqueios.stream().noneMatch(b -> b.cruza(inicio, fim))
                            && ocupados.stream().noneMatch(o -> o.cruza(inicio, fim))) {
                        livres.add(inicio);
                    }
                }
            }
        }
        return livres;
    }

    private Optional<IntervaloAtendimento> intervaloQueCruza(DiaDaSemana dia, LocalTime inicio, LocalTime fim) {
        return intervalos.stream()
                .filter(i -> i.getDiaSemana() == dia && i.getInicio().isBefore(fim) && i.getFim().isAfter(inicio))
                .findFirst();
    }

    private static int minutoDoDia(LocalTime hora) {
        return hora.toSecondOfDay() / 60;
    }
}
