package com.exemplo.agendamento.domain;

import com.exemplo.agendamento.exception.RegraDeNegocioException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Duration;
import java.time.Instant;

/** Período [inicio, fim) em que o médico não atende: bloqueio pontual ou férias. Guarda quem criou. */
@Entity
@Table(name = "bloqueios_agenda")
public class BloqueioAgenda {

    public static final Duration DURACAO_MAXIMA = Duration.ofDays(366);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "medico_id", nullable = false, updatable = false)
    private Long medicoId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private TipoBloqueio tipo;

    @Column(nullable = false, updatable = false)
    private Instant inicio;

    @Column(nullable = false, updatable = false)
    private Instant fim;

    @Column(updatable = false)
    private String motivo;

    @Column(name = "criado_por_id", nullable = false, updatable = false)
    private Long criadoPorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "criado_por_papel", nullable = false, length = 20, updatable = false)
    private Papel criadoPorPapel;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private Instant criadoEm;

    protected BloqueioAgenda() {
    }

    private BloqueioAgenda(Long medicoId, TipoBloqueio tipo, Instant inicio, Instant fim, String motivo,
                           Responsavel responsavel, Instant criadoEm) {
        this.medicoId = medicoId;
        this.tipo = tipo;
        this.inicio = inicio;
        this.fim = fim;
        this.motivo = motivo;
        this.criadoPorId = responsavel.usuarioId();
        this.criadoPorPapel = responsavel.papel();
        this.criadoEm = criadoEm;
    }

    /**
     * Período precisa terminar depois de começar, não pode ter terminado e tem no máximo {@link #DURACAO_MAXIMA}.
     * Conflito com consultas já agendadas é verificado no serviço (depende do banco).
     */
    public static BloqueioAgenda criar(Long medicoId, TipoBloqueio tipo, Instant inicio, Instant fim, String motivo,
                                       Responsavel responsavel, Instant agora) {
        if (!fim.isAfter(inicio)) {
            throw new RegraDeNegocioException("O fim do período deve ser posterior ao início");
        }
        if (!fim.isAfter(agora)) {
            throw new RegraDeNegocioException("Não é permitido bloquear um período que já terminou");
        }
        if (Duration.between(inicio, fim).compareTo(DURACAO_MAXIMA) > 0) {
            throw new RegraDeNegocioException("O período pode ter no máximo 366 dias");
        }
        return new BloqueioAgenda(medicoId, tipo, inicio, fim, motivo, responsavel, agora);
    }

    public boolean cruza(Instant outroInicio, Instant outroFim) {
        return inicio.isBefore(outroFim) && fim.isAfter(outroInicio);
    }

    public Long getId() { return id; }
    public Long getMedicoId() { return medicoId; }
    public TipoBloqueio getTipo() { return tipo; }
    public Instant getInicio() { return inicio; }
    public Instant getFim() { return fim; }
    public String getMotivo() { return motivo; }
    public Long getCriadoPorId() { return criadoPorId; }
    public Papel getCriadoPorPapel() { return criadoPorPapel; }
    public Instant getCriadoEm() { return criadoEm; }
}
