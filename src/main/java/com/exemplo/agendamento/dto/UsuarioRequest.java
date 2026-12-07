package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.Papel;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Novo usuário. PACIENTE exige {@code pacienteId}; MEDICO exige {@code medicoId}; ADMIN e RECEPCAO não têm vínculo.
 * A senha segue a {@link com.exemplo.agendamento.security.PoliticaDeSenha PoliticaDeSenha}: de 12 a 72 caracteres
 * (e até 72 bytes, limite do BCrypt), com maiúsculas, minúsculas e números, sem ser comum nem conter o e-mail.
 */
@SenhaForte
public record UsuarioRequest(
        @Schema(example = "maria.souza@exemplo.com") @NotBlank @Email @Size(max = 120) String email,
        @Schema(example = "Senha-ficticia-123") @NotBlank @Size(min = 12, max = 72) String senha,
        @NotNull Papel papel,
        Long pacienteId,
        Long medicoId
) {

    @Override
    public String toString() {
        return "UsuarioRequest[email=" + email + ", senha=***, papel=" + papel
                + ", pacienteId=" + pacienteId + ", medicoId=" + medicoId + "]";
    }
}
