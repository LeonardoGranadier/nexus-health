package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.Especialidade;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record MedicoRequest(
        @Schema(example = "Dr. João Exemplo")
        @NotBlank @Size(max = 120) String nome,

        @Schema(description = "Número do CRM + UF", example = "123456/SP")
        @NotBlank @Pattern(regexp = "\\d{4,7}/[A-Z]{2}", message = "deve seguir o formato 123456/UF") String crm,

        @NotNull Especialidade especialidade,

        @Schema(example = "joao.exemplo@exemplo.com")
        @NotBlank @Email @Size(max = 120) String email
) {
}
