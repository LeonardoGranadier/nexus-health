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

/** Registro imutável de uma troca de horário da consulta (reagendamento). */
@Entity
@Table(name = "consultas_historico_horarios")
public class HistoricoHorarioConsulta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "consulta_id", nullable = false, updatable = false)
    private Consulta consulta;

    @Column(name = "inicio_anterior", nullable = false, updatable = false)
    private Instant inicioAnterior;

    @Column(name = "fim_anterior", nullable = false, updatable = false)
    private Instant fimAnterior;

    @Column(name = "inicio_novo", nullable = false, updatable = false)
    private Instant inicioNovo;

    @Column(name = "fim_novo", nullable = false, updatable = false)
    private Instant fimNovo;

    @Column(updatable = false)
    private String motivo;

    @Column(name = "reagendada_em", nullable = false, updatable = false)
    private Instant reagendadaEm;

    @Column(name = "reagendada_por_id", updatable = false)
    private Long reagendadaPorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "reagendada_por_papel", length = 20, updatable = false)
    private Papel reagendadaPorPapel;

    protected HistoricoHorarioConsulta() {
    }

    HistoricoHorarioConsulta(Consulta consulta, Instant inicioAnterior, Instant fimAnterior,
                             Instant inicioNovo, Instant fimNovo, String motivo, Instant reagendadaEm,
                             Responsavel responsavel) {
        this.consulta = consulta;
        this.inicioAnterior = inicioAnterior;
        this.fimAnterior = fimAnterior;
        this.inicioNovo = inicioNovo;
        this.fimNovo = fimNovo;
        this.motivo = motivo;
        this.reagendadaEm = reagendadaEm;
        this.reagendadaPorId = responsavel.usuarioId();
        this.reagendadaPorPapel = responsavel.papel();
    }

    public Long getId() { return id; }
    public Consulta getConsulta() { return consulta; }
    public Instant getInicioAnterior() { return inicioAnterior; }
    public Instant getFimAnterior() { return fimAnterior; }
    public Instant getInicioNovo() { return inicioNovo; }
    public Instant getFimNovo() { return fimNovo; }
    public String getMotivo() { return motivo; }
    public Instant getReagendadaEm() { return reagendadaEm; }
    public Long getReagendadaPorId() { return reagendadaPorId; }
    public Papel getReagendadaPorPapel() { return reagendadaPorPapel; }
}
