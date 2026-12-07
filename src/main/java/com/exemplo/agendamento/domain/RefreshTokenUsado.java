package com.exemplo.agendamento.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Refresh token já trocado de uma sessão (só o hash). Reapresentar qualquer um deles, de qualquer geração, revoga a
 * sessão. Somente inserção.
 */
@Entity
@Table(name = "sessoes_refresh_tokens_usados")
public class RefreshTokenUsado {

    @Id
    @Column(name = "refresh_token_hash", length = 64)
    private String refreshTokenHash;

    @Column(name = "sessao_id", nullable = false, updatable = false)
    private UUID sessaoId;

    @Column(name = "usado_em", nullable = false, updatable = false)
    private Instant usadoEm;

    protected RefreshTokenUsado() {
    }

    public RefreshTokenUsado(String refreshTokenHash, UUID sessaoId, Instant usadoEm) {
        this.refreshTokenHash = refreshTokenHash;
        this.sessaoId = sessaoId;
        this.usadoEm = usadoEm;
    }

    public String getRefreshTokenHash() {
        return refreshTokenHash;
    }

    public UUID getSessaoId() {
        return sessaoId;
    }
}
