package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.Papel;

/** Usuário que fez a alteração e o papel que tinha no momento. */
public record ResponsavelResponse(Long usuarioId, Papel papel) {

    /** Registros anteriores ao controle de acesso não têm responsável. */
    public static ResponsavelResponse de(Long usuarioId, Papel papel) {
        return usuarioId == null ? null : new ResponsavelResponse(usuarioId, papel);
    }
}
