package com.exemplo.agendamento.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AdendoProntuarioRequest(@NotBlank @Size(max = 10000) String texto) {}
