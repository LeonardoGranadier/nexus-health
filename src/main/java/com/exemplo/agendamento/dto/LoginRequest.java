package com.exemplo.agendamento.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @Schema(example = "recepcao@exemplo.com") @NotBlank @Size(max = 120) String email,
        @Schema(example = "Senha-ficticia-123") @NotBlank @Size(max = 72) String senha
) {

    @Override
    public String toString() {
        return "LoginRequest[email=" + email + ", senha=***]";
    }
}
