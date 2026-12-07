package com.exemplo.agendamento.domain;

import com.exemplo.agendamento.exception.RegraDeNegocioException;

import java.time.Duration;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;

/**
 * Regras de montagem da agenda semanal: períodos e intervalos em minuto exato, sem sobreposição no mesmo dia,
 * cada período comportando ao menos uma consulta e cada intervalo dentro de um período de atendimento.
 */
public final class AgendaSemanal {

    private AgendaSemanal() {
    }

    public static void validar(List<HorarioAtendimento> horarios, List<IntervaloAtendimento> intervalos) {
        for (HorarioAtendimento h : horarios) {
            exigirPeriodoValido("horário de atendimento", h.getDiaSemana(), h.getInicio(), h.getFim());
            if (Duration.between(h.getInicio(), h.getFim()).compareTo(Consulta.DURACAO) < 0) {
                throw new RegraDeNegocioException("O horário de atendimento de " + h.getDiaSemana() + " "
                        + faixa(h.getInicio(), h.getFim()) + " não comporta uma consulta de 30 minutos");
            }
        }
        for (IntervaloAtendimento i : intervalos) {
            exigirPeriodoValido(i.getTipo().descricao(), i.getDiaSemana(), i.getInicio(), i.getFim());
            boolean dentroDoAtendimento = horarios.stream().anyMatch(h -> h.getDiaSemana() == i.getDiaSemana()
                    && !i.getInicio().isBefore(h.getInicio()) && !i.getFim().isAfter(h.getFim()));
            if (!dentroDoAtendimento) {
                throw new RegraDeNegocioException("O " + i.getTipo().descricao() + " de " + i.getDiaSemana() + " "
                        + faixa(i.getInicio(), i.getFim()) + " precisa estar dentro de um horário de atendimento");
            }
        }
        exigirSemSobreposicao("horários de atendimento", horarios.stream()
                .map(h -> new Faixa(h.getDiaSemana(), h.getInicio(), h.getFim())).toList());
        exigirSemSobreposicao("intervalos", intervalos.stream()
                .map(i -> new Faixa(i.getDiaSemana(), i.getInicio(), i.getFim())).toList());
    }

    private static void exigirPeriodoValido(String nome, DiaDaSemana dia, LocalTime inicio, LocalTime fim) {
        if (!minutoExato(inicio) || !minutoExato(fim)) {
            throw new RegraDeNegocioException("O " + nome + " de " + dia
                    + " deve estar em minuto exato, sem segundos");
        }
        if (!fim.isAfter(inicio)) {
            throw new RegraDeNegocioException("O " + nome + " de " + dia + " " + faixa(inicio, fim)
                    + " deve terminar depois de começar");
        }
    }

    private static void exigirSemSobreposicao(String nome, List<Faixa> faixas) {
        List<Faixa> ordenadas = faixas.stream()
                .sorted(Comparator.comparing(Faixa::dia).thenComparing(Faixa::inicio))
                .toList();
        for (int i = 1; i < ordenadas.size(); i++) {
            Faixa anterior = ordenadas.get(i - 1);
            Faixa atual = ordenadas.get(i);
            if (anterior.dia() == atual.dia() && atual.inicio().isBefore(anterior.fim())) {
                throw new RegraDeNegocioException("Os " + nome + " de " + atual.dia() + " se sobrepõem: "
                        + faixa(anterior.inicio(), anterior.fim()) + " e " + faixa(atual.inicio(), atual.fim()));
            }
        }
    }

    private static boolean minutoExato(LocalTime hora) {
        return hora.getSecond() == 0 && hora.getNano() == 0;
    }

    private static String faixa(LocalTime inicio, LocalTime fim) {
        return inicio + "–" + fim;
    }

    private record Faixa(DiaDaSemana dia, LocalTime inicio, LocalTime fim) {
    }
}
