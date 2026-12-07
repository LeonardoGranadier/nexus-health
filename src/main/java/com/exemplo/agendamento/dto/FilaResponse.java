package com.exemplo.agendamento.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Fila do médico no dia: atendimentos pelo horário da consulta e, no empate, pela hora do check-in.
 * {@code posicao} numera só quem está AGUARDANDO (1 = próximo a ser chamado); nos demais status é {@code null}.
 * Itens AGENDADO (consulta sem check-in, só com {@code incluirAgendados}) não têm id de atendimento.
 */
public record FilaResponse(Long medicoId, LocalDate data, int aguardando, int agendados, List<Item> itens,
                           List<AtendimentoResponse> pendentesAnteriores) {

    public FilaResponse(Long medicoId, LocalDate data, int aguardando, int agendados, List<Item> itens) {
        this(medicoId, data, aguardando, agendados, itens, List.of());
    }

    public record Item(Integer posicao, AtendimentoResponse atendimento) {
    }
}
