package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Disponibilidade;
import com.exemplo.agendamento.domain.Feriado;
import com.exemplo.agendamento.repository.BloqueioAgendaRepository;
import com.exemplo.agendamento.repository.FeriadoRepository;
import com.exemplo.agendamento.repository.HorarioAtendimentoRepository;
import com.exemplo.agendamento.repository.IntervaloAtendimentoRepository;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.stream.Collectors;

/** Monta a {@link Disponibilidade} de um médico com o que o banco tem para o período [de, ate). */
@Component
public class CarregadorDeDisponibilidade {

    private final HorarioAtendimentoRepository horarioRepository;
    private final IntervaloAtendimentoRepository intervaloRepository;
    private final BloqueioAgendaRepository bloqueioRepository;
    private final FeriadoRepository feriadoRepository;
    private final ZoneId zona;

    public CarregadorDeDisponibilidade(HorarioAtendimentoRepository horarioRepository,
                                       IntervaloAtendimentoRepository intervaloRepository,
                                       BloqueioAgendaRepository bloqueioRepository,
                                       FeriadoRepository feriadoRepository, ZoneId zonaDeExibicao) {
        this.horarioRepository = horarioRepository;
        this.intervaloRepository = intervaloRepository;
        this.bloqueioRepository = bloqueioRepository;
        this.feriadoRepository = feriadoRepository;
        this.zona = zonaDeExibicao;
    }

    public Disponibilidade carregar(Long medicoId, Instant de, Instant ate) {
        LocalDate primeiroDia = LocalDate.ofInstant(de, zona);
        LocalDate ultimoDia = LocalDate.ofInstant(ate, zona);
        Map<LocalDate, String> feriados = feriadoRepository.findByDataBetweenOrderByData(primeiroDia, ultimoDia)
                .stream()
                .collect(Collectors.toMap(Feriado::getData, Feriado::getDescricao));
        return new Disponibilidade(zona,
                horarioRepository.findByMedicoId(medicoId),
                intervaloRepository.findByMedicoId(medicoId),
                bloqueioRepository.findQueCruzam(medicoId, de, ate),
                feriados);
    }
}
