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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Duration;
import java.time.Instant;

/**
 * Atendimento de uma consulta no dia: nasce no check-in (AGENDADO → AGUARDANDO) e avança pela fila do médico.
 * Cada mudança de status devolve o registro de histórico, que o serviço persiste.
 * <p>
 * O check-in abre 1 hora antes do início da consulta e fecha no fim do horário dela. Como o cancelamento e o
 * reagendamento da consulta só são aceitos até 2 horas antes, uma consulta com check-in não muda mais de horário.
 */
@Entity
@Table(name = "atendimentos")
public class Atendimento {

    public static final Duration ANTECEDENCIA_MAXIMA_CHECKIN = Duration.ofHours(1);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "consulta_id", nullable = false, updatable = false)
    private Consulta consulta;

    @Column(name = "medico_id", nullable = false, updatable = false)
    private Long medicoId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatusAtendimento status;

    @Column(name = "checkin_em", nullable = false, updatable = false)
    private Instant checkinEm;

    @Column(name = "checkin_por_id", nullable = false, updatable = false)
    private Long checkinPorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "checkin_por_papel", nullable = false, length = 20, updatable = false)
    private Papel checkinPorPapel;

    @Column(name = "chamado_em")
    private Instant chamadoEm;

    @Column(name = "iniciado_em")
    private Instant iniciadoEm;

    @Column(name = "encerrado_em")
    private Instant encerradoEm;

    @Column(name = "motivo_cancelamento")
    private String motivoCancelamento;

    @Version
    @Column(nullable = false)
    private Long versao;

    protected Atendimento() {
    }

    private Atendimento(Consulta consulta, Instant agora, Responsavel responsavel) {
        this.consulta = consulta;
        this.medicoId = consulta.getMedico().getId();
        this.status = StatusAtendimento.AGUARDANDO;
        this.checkinEm = agora;
        this.checkinPorId = responsavel.usuarioId();
        this.checkinPorPapel = responsavel.papel();
    }

    /** Check-in do paciente: só consulta agendada, de 1 hora antes do início até o fim do horário dela. */
    public static Atendimento checkin(Consulta consulta, Instant agora, Responsavel responsavel) {
        if (!consulta.isAgendada()) {
            throw new RegraDeNegocioException("Não é permitido fazer check-in de consulta cancelada");
        }
        if (agora.isBefore(consulta.getInicio().minus(ANTECEDENCIA_MAXIMA_CHECKIN))) {
            throw new RegraDeNegocioException(
                    "Check-in permitido somente a partir de 1 hora antes do início da consulta");
        }
        if (!agora.isBefore(consulta.getFim())) {
            throw new RegraDeNegocioException("Check-in não permitido depois do fim do horário da consulta");
        }
        return new Atendimento(consulta, agora, responsavel);
    }

    /** Primeiro registro do histórico (AGENDADO → AGUARDANDO), gravado junto com o check-in. */
    public HistoricoStatusAtendimento historicoDoCheckin() {
        return new HistoricoStatusAtendimento(this, StatusAtendimento.AGENDADO, StatusAtendimento.AGUARDANDO, null,
                checkinEm,
                new Responsavel(checkinPorId, checkinPorPapel));
    }

    public HistoricoStatusAtendimento chamar(Instant agora, Responsavel responsavel) {
        var historico = mudarPara(StatusAtendimento.CHAMADO, null, agora, responsavel);
        this.chamadoEm = agora;
        return historico;
    }

    public HistoricoStatusAtendimento iniciar(Instant agora, Responsavel responsavel) {
        var historico = mudarPara(StatusAtendimento.EM_ATENDIMENTO, null, agora, responsavel);
        this.iniciadoEm = agora;
        return historico;
    }

    public HistoricoStatusAtendimento finalizar(Instant agora, Responsavel responsavel) {
        var historico = mudarPara(StatusAtendimento.FINALIZADO, null, agora, responsavel);
        this.encerradoEm = agora;
        return historico;
    }

    /** Paciente chamado que não se apresentou. */
    public HistoricoStatusAtendimento registrarNaoComparecimento(Instant agora, Responsavel responsavel) {
        var historico = mudarPara(StatusAtendimento.NAO_COMPARECEU, null, agora, responsavel);
        this.encerradoEm = agora;
        return historico;
    }

    /** Tira o paciente da fila antes do atendimento começar (desistência, check-in errado). */
    public HistoricoStatusAtendimento cancelar(String motivo, Instant agora, Responsavel responsavel) {
        var historico = mudarPara(StatusAtendimento.CANCELADO, motivo, agora, responsavel);
        this.encerradoEm = agora;
        this.motivoCancelamento = motivo;
        return historico;
    }

    private HistoricoStatusAtendimento mudarPara(StatusAtendimento destino, String motivo, Instant agora,
                                                 Responsavel responsavel) {
        exigirTransicao(destino);
        var historico = new HistoricoStatusAtendimento(this, status, destino, motivo, agora, responsavel);
        this.status = destino;
        return historico;
    }

    /** Exposto para o serviço rejeitar a transição antes de outras checagens que dependem do banco. */
    public void exigirTransicao(StatusAtendimento destino) {
        if (!status.podeIrPara(destino)) {
            throw new RegraDeNegocioException(
                    "Atendimento com status " + status + " não pode passar para " + destino);
        }
    }

    /**
     * Espera do paciente: do check-in ao início do atendimento. Sem início, até o encerramento (cancelado ou não
     * compareceu) ou, se ainda está na fila, até {@code agora}.
     */
    public Duration tempoDeEspera(Instant agora) {
        Instant fimDaEspera = iniciadoEm != null ? iniciadoEm : encerradoEm != null ? encerradoEm : agora;
        return naoNegativa(Duration.between(checkinEm, fimDaEspera));
    }

    /** Duração do atendimento: do início ao término; em andamento, até {@code agora}; sem início, {@code null}. */
    public Duration duracao(Instant agora) {
        if (iniciadoEm == null) {
            return null;
        }
        return naoNegativa(Duration.between(iniciadoEm, encerradoEm != null ? encerradoEm : agora));
    }

    private static Duration naoNegativa(Duration duracao) {
        return duracao.isNegative() ? Duration.ZERO : duracao;
    }

    public Long getId() { return id; }
    public Consulta getConsulta() { return consulta; }
    public Long getMedicoId() { return medicoId; }
    public StatusAtendimento getStatus() { return status; }
    public Instant getCheckinEm() { return checkinEm; }
    public Long getCheckinPorId() { return checkinPorId; }
    public Papel getCheckinPorPapel() { return checkinPorPapel; }
    public Instant getChamadoEm() { return chamadoEm; }
    public Instant getIniciadoEm() { return iniciadoEm; }
    public Instant getEncerradoEm() { return encerradoEm; }
    public String getMotivoCancelamento() { return motivoCancelamento; }
    public Long getVersao() { return versao; }
}
