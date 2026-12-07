package com.exemplo.agendamento.domain;

import com.exemplo.agendamento.exception.RegraDeNegocioException;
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
import jakarta.persistence.Version;

import java.time.Duration;
import java.time.Instant;

@Entity
@Table(name = "consultas")
public class Consulta {

    public static final Duration DURACAO = Duration.ofMinutes(30);
    public static final Duration ANTECEDENCIA_MINIMA_CANCELAMENTO = Duration.ofHours(2);
    public static final Duration ANTECEDENCIA_MINIMA_REAGENDAMENTO = Duration.ofHours(2);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "paciente_id", nullable = false)
    private Paciente paciente;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "medico_id", nullable = false)
    private Medico medico;

    @Column(nullable = false)
    private Instant inicio;

    @Column(nullable = false)
    private Instant fim;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatusConsulta status;

    @Column(name = "motivo_cancelamento")
    private String motivoCancelamento;

    @Column(name = "cancelada_em")
    private Instant canceladaEm;

    @Column(name = "cancelada_por_id")
    private Long canceladaPorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancelada_por_papel", length = 20)
    private Papel canceladaPorPapel;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private Instant criadoEm;

    @Version
    @Column(nullable = false)
    private Long versao;

    protected Consulta() {
    }

    private Consulta(Paciente paciente, Medico medico, Instant inicio, Instant criadoEm) {
        this.paciente = paciente;
        this.medico = medico;
        this.inicio = inicio;
        this.fim = inicio.plus(DURACAO);
        this.status = StatusConsulta.AGENDADA;
        this.criadoEm = criadoEm;
    }

    public static Consulta agendar(Paciente paciente, Medico medico, Instant inicio, Instant agora) {
        if (!inicio.isAfter(agora)) {
            throw new RegraDeNegocioException("Não é permitido agendar consultas no passado");
        }
        return new Consulta(paciente, medico, inicio, agora);
    }

    /**
     * Cancelamento é lógico: a consulta continua no histórico com status CANCELADA.
     * Só consultas agendadas, e até 2 horas antes do início. Guarda quem cancelou.
     */
    public void cancelar(String motivo, Instant agora, Responsavel responsavel) {
        if (!isAgendada()) {
            throw new RegraDeNegocioException("A consulta já está cancelada");
        }
        if (!podeSerCanceladaEm(agora)) {
            throw new RegraDeNegocioException(
                    "Cancelamento permitido somente até 2 horas antes do início da consulta");
        }
        cancelarPorAtendimento(motivo, agora, responsavel);
    }

    /** Cancelamento operacional autorizado da fila, após o check-in. */
    public void cancelarPorAtendimento(String motivo, Instant agora, Responsavel responsavel) {
        if (!isAgendada()) {
            throw new RegraDeNegocioException("A consulta já está cancelada");
        }
        this.status = StatusConsulta.CANCELADA;
        this.motivoCancelamento = motivo;
        this.canceladaEm = agora;
        this.canceladaPorId = responsavel.usuarioId();
        this.canceladaPorPapel = responsavel.papel();
    }

    public boolean isAgendada() {
        return status == StatusConsulta.AGENDADA;
    }

    public boolean podeSerCanceladaEm(Instant agora) {
        return !agora.plus(ANTECEDENCIA_MINIMA_CANCELAMENTO).isAfter(inicio);
    }

    public boolean podeSerReagendadaEm(Instant agora) {
        return !agora.plus(ANTECEDENCIA_MINIMA_REAGENDAMENTO).isAfter(inicio);
    }

    /**
     * Regras de status e prazo do reagendamento. Exposto para o serviço validar antes de consultar conflitos
     * (que dependem do banco); {@link #reagendar} aplica as mesmas regras de novo.
     */
    public void validarReagendamento(Instant novoInicio, Instant agora) {
        if (!isAgendada()) {
            throw new RegraDeNegocioException("Não é permitido reagendar uma consulta cancelada");
        }
        if (!podeSerReagendadaEm(agora)) {
            throw new RegraDeNegocioException(
                    "Reagendamento permitido somente até 2 horas antes do início da consulta");
        }
        if (!novoInicio.isAfter(agora)) {
            throw new RegraDeNegocioException("Não é permitido reagendar para um horário no passado");
        }
        if (novoInicio.equals(inicio)) {
            throw new RegraDeNegocioException("O novo horário deve ser diferente do horário atual da consulta");
        }
    }

    /**
     * Troca o horário mantendo a mesma consulta (mesmo id) e devolve o registro com o horário anterior,
     * que deve ser persistido para preservar o histórico (com quem reagendou). O conflito de agenda fica no serviço
     * (depende do banco).
     */
    public HistoricoHorarioConsulta reagendar(Instant novoInicio, String motivo, Instant agora,
                                              Responsavel responsavel) {
        validarReagendamento(novoInicio, agora);
        Instant novoFim = novoInicio.plus(DURACAO);
        var historico = new HistoricoHorarioConsulta(this, inicio, fim, novoInicio, novoFim, motivo, agora,
                responsavel);
        this.inicio = novoInicio;
        this.fim = novoFim;
        return historico;
    }

    public Long getId() { return id; }
    public Paciente getPaciente() { return paciente; }
    public Medico getMedico() { return medico; }
    public Instant getInicio() { return inicio; }
    public Instant getFim() { return fim; }
    public StatusConsulta getStatus() { return status; }
    public String getMotivoCancelamento() { return motivoCancelamento; }
    public Instant getCanceladaEm() { return canceladaEm; }
    public Long getCanceladaPorId() { return canceladaPorId; }
    public Papel getCanceladaPorPapel() { return canceladaPorPapel; }
    public Instant getCriadoEm() { return criadoEm; }
    public Long getVersao() { return versao; }
}
