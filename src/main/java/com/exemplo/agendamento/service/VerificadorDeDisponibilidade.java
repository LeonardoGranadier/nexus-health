package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Medico;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.TravaDosFeriados;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Impede agendar ou reagendar fora da disponibilidade do médico (HTTP 422).
 * <p>
 * Deve ser chamado com o médico já travado (SELECT ... FOR UPDATE): agenda semanal, bloqueios e férias só mudam
 * com esse mesmo lock, então não mudam até o fim da transação. Feriados não dependem do médico e são protegidos
 * pelo lock consultivo compartilhado de {@link TravaDosFeriados}.
 * <p>
 * Médico sem agenda configurada continua sem restrição de horário (compatibilidade com o cadastro anterior).
 */
@Component
public class VerificadorDeDisponibilidade {

    private final CarregadorDeDisponibilidade carregador;
    private final TravaDosFeriados travaDosFeriados;

    public VerificadorDeDisponibilidade(CarregadorDeDisponibilidade carregador, TravaDosFeriados travaDosFeriados) {
        this.carregador = carregador;
        this.travaDosFeriados = travaDosFeriados;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void exigirDisponivel(Medico medico, Instant inicio, Instant fim) {
        if (!medico.isAgendaConfigurada()) {
            return;
        }
        travaDosFeriados.compartilhada();
        carregador.carregar(medico.getId(), inicio, fim)
                .motivoDaIndisponibilidade(inicio, fim)
                .ifPresent(motivo -> {
                    throw new RegraDeNegocioException("O horário está fora da disponibilidade do médico: " + motivo);
                });
    }
}
