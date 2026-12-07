package com.exemplo.agendamento.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Sessão aberta por um login. O access token carrega o id da sessão; revogar a sessão (logout, reuso de refresh
 * token, usuário desativado) invalida o access token e o refresh token na hora.
 * <p>
 * Cada renovação estende {@code expiraEm}, mas nunca além de {@code expiraAbsolutaEm}: depois do prazo absoluto
 * (contado do login) é preciso autenticar de novo, mesmo renovando sempre.
 */
@Entity
@Table(name = "sessoes")
public class Sessao {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false, updatable = false)
    private Usuario usuario;

    @Column(name = "refresh_token_hash", nullable = false, length = 64)
    private String refreshTokenHash;

    @Column(name = "refresh_token_anterior_hash", length = 64)
    private String refreshTokenAnteriorHash;

    @Column(name = "criada_em", nullable = false, updatable = false)
    private Instant criadaEm;

    @Column(name = "renovada_em")
    private Instant renovadaEm;

    @Column(name = "expira_em", nullable = false)
    private Instant expiraEm;

    @Column(name = "expira_absoluta_em", nullable = false, updatable = false)
    private Instant expiraAbsolutaEm;

    @Column(name = "revogada_em")
    private Instant revogadaEm;

    protected Sessao() {
    }

    /**
     * @param validade     validade do refresh token (renovada a cada troca)
     * @param duracaoMaxima prazo absoluto da sessão, contado deste login
     */
    public Sessao(Usuario usuario, String refreshTokenHash, Instant agora, Duration validade, Duration duracaoMaxima) {
        this.id = UUID.randomUUID();
        this.usuario = usuario;
        this.refreshTokenHash = refreshTokenHash;
        this.criadaEm = agora;
        this.expiraAbsolutaEm = agora.plus(duracaoMaxima);
        this.expiraEm = limitar(agora.plus(validade));
    }

    public boolean isAtivaEm(Instant agora) {
        return revogadaEm == null && agora.isBefore(expiraEm) && usuario.isAtivo();
    }

    /** Troca o refresh token (rotação). O anterior passa ao histórico de usados, só para detectar reuso. */
    public void renovar(String novoRefreshTokenHash, Instant agora, Duration validade) {
        this.refreshTokenAnteriorHash = refreshTokenHash;
        this.refreshTokenHash = novoRefreshTokenHash;
        this.renovadaEm = agora;
        this.expiraEm = limitar(agora.plus(validade));
    }

    public void revogar(Instant agora) {
        if (revogadaEm == null) {
            this.revogadaEm = agora;
        }
    }

    private Instant limitar(Instant expiracao) {
        return expiracao.isAfter(expiraAbsolutaEm) ? expiraAbsolutaEm : expiracao;
    }

    public UUID getId() {
        return id;
    }

    public Usuario getUsuario() {
        return usuario;
    }

    public String getRefreshTokenHash() {
        return refreshTokenHash;
    }

    public Instant getExpiraEm() {
        return expiraEm;
    }

    public Instant getExpiraAbsolutaEm() {
        return expiraAbsolutaEm;
    }

    public Instant getRevogadaEm() {
        return revogadaEm;
    }
}
