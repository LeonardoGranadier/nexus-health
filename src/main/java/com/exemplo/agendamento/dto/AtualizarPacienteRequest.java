package com.exemplo.agendamento.dto;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

/** Substitui campos cadastrais editáveis. CPF e vínculo de login não são alterados. */
public record AtualizarPacienteRequest(
        @NotBlank @Size(max = 120) String nome,
        @NotBlank @Email @Size(max = 120) String email,
        @Pattern(regexp = "\\d{10,11}") String telefone,
        @NotNull @Past LocalDate dataNascimento
) {}
