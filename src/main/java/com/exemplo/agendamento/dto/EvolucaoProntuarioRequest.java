package com.exemplo.agendamento.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Conteúdo informado integralmente pelo médico; prescrição é registro, não emissão de receita assinada. */
public record EvolucaoProntuarioRequest(
        @Size(max = 2000) String queixaPrincipal,
        @Size(max = 10000) String anamnese,
        @Size(max = 10000) String alergias,
        @Valid SinaisVitaisRequest sinaisVitais,
        @Size(max = 10000) String hipoteseDiagnostica,
        @NotBlank @Size(max = 10000) String evolucao,
        @Size(max = 10000) String prescricao
) {}
