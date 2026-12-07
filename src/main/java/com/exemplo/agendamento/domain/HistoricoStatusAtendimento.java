package com.exemplo.agendamento.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

/** Registro imutável de uma mudança de status do atendimento. O check-in é registrado como AGENDADO → AGUARDANDO. */
@Entity
@Table(name = "atendimentos_historico_status")
public class HistoricoStatusAtendimento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "atendimento_id", nullable = false, updatable = false)
    private Atendimento atendimento;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_anterior", nullable = false, length = 20, updatable = false)
    private StatusAtendimento statusAnterior;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_novo", nullable = false, length = 20, updatable = false)
    private StatusAtendimento statusNovo;

    @Column(updatable = false)
    private String motivo;

    @Column(name = "alterado_em", nullable = false, updatable = false)
    private Instant alteradoEm;

    @Column(name = "alterado_por_id", nullable = false, updatable = false)
    private Long alteradoPorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "alterado_por_papel", nullable = false, length = 20, updatable = false)
    private Papel alteradoPorPapel;

    protected HistoricoStatusAtendimento() {
    }

    HistoricoStatusAtendimento(Atendimento atendimento, StatusAtendimento statusAnterior,
                               StatusAtendimento statusNovo, String motivo, Instant alteradoEm,
                               Responsavel responsavel) {
        this.atendimento = atendimento;
        this.statusAnterior = statusAnterior;
        this.statusNovo = statusNovo;
        this.motivo = motivo;
        this.alteradoEm = alteradoEm;
        this.alteradoPorId = responsavel.usuarioId();
        this.alteradoPorPapel = responsavel.papel();
    }

    public Long getId() { return id; }
    public Atendimento getAtendimento() { return atendimento; }
    public StatusAtendimento getStatusAnterior() { return statusAnterior; }
    public StatusAtendimento getStatusNovo() { return statusNovo; }
    public String getMotivo() { return motivo; }
    public Instant getAlteradoEm() { return alteradoEm; }
    public Long getAlteradoPorId() { return alteradoPorId; }
    public Papel getAlteradoPorPapel() { return alteradoPorPapel; }
}
