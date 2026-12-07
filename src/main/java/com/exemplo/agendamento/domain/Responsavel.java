package com.exemplo.agendamento.domain;

import java.util.Objects;

/** Quem fez uma alteração na consulta: id do usuário e o papel que ele tinha no momento. */
public record Responsavel(Long usuarioId, Papel papel) {

    public Responsavel {
        Objects.requireNonNull(usuarioId, "usuarioId");
        Objects.requireNonNull(papel, "papel");
    }
}
