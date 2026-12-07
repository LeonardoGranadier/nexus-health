package com.exemplo.agendamento.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.hibernate.validator.constraints.br.CPF;

import java.time.LocalDate;

public record PacienteRequest(
        @Schema(example = "Maria Fictícia da Silva")
        @NotBlank @Size(max = 120) String nome,

        @Schema(description = "CPF com 11 dígitos, sem pontuação", example = "52998224725")
        @NotBlank @Pattern(regexp = "\\d{11}", message = "deve conter 11 dígitos numéricos") @CPF String cpf,

        @Schema(example = "maria.ficticia@exemplo.com")
        @NotBlank @Email @Size(max = 120) String email,

        @Schema(description = "DDD + número, só dígitos", example = "11987654321")
        @Pattern(regexp = "\\d{10,11}", message = "deve conter 10 ou 11 dígitos numéricos") String telefone,

        @Schema(example = "1990-05-20")
        @NotNull @Past LocalDate dataNascimento
) {
}
