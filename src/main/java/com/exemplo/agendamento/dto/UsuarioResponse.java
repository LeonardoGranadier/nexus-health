package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.Usuario;

import java.time.OffsetDateTime;
import java.time.ZoneId;

public record UsuarioResponse(Long id, String email, Papel papel, Long pacienteId, Long medicoId, boolean ativo,
                              OffsetDateTime criadoEm) {

    public static UsuarioResponse de(Usuario u, ZoneId zona) {
        return new UsuarioResponse(u.getId(), u.getEmail(), u.getPapel(), u.getPacienteId(), u.getMedicoId(),
                u.isAtivo(), u.getCriadoEm().atZone(zona).toOffsetDateTime());
    }

    /** Versão para listagens: e-mail mascarado. */
    public UsuarioResponse mascarado() {
        return new UsuarioResponse(id, Mascara.email(email), papel, pacienteId, medicoId, ativo, criadoEm);
    }
}
