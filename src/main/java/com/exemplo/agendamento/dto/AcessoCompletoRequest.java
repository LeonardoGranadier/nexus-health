package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.MotivoAcesso;
import jakarta.validation.constraints.NotNull;

public record AcessoCompletoRequest(@NotNull MotivoAcesso motivo) {}
