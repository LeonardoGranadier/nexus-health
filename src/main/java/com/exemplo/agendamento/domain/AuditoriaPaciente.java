package com.exemplo.agendamento.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;

@Entity
@Immutable
@Table(name = "auditoria_pacientes")
public class AuditoriaPaciente {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "paciente_id", nullable = false)
    private Long pacienteId;
    @Column(name = "usuario_id", nullable = false)
    private Long usuarioId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Papel papel;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private OperacaoAuditoria operacao;
    @Enumerated(EnumType.STRING)
    @Column(length = 40)
    private MotivoAcesso motivo;
    @Column(name = "campos_alterados", length = 100)
    private String camposAlterados;
    @Column(name = "ocorrido_em", nullable = false)
    private Instant ocorridoEm;

    protected AuditoriaPaciente() {}

    public AuditoriaPaciente(Long pacienteId, Responsavel responsavel, OperacaoAuditoria operacao,
                             MotivoAcesso motivo, String camposAlterados, Instant ocorridoEm) {
        this.pacienteId = pacienteId;
        this.usuarioId = responsavel.usuarioId();
        this.papel = responsavel.papel();
        this.operacao = operacao;
        this.motivo = motivo;
        this.camposAlterados = camposAlterados;
        this.ocorridoEm = ocorridoEm;
    }

    public Long getId() { return id; }
    public Long getPacienteId() { return pacienteId; }
    public Long getUsuarioId() { return usuarioId; }
    public Papel getPapel() { return papel; }
    public OperacaoAuditoria getOperacao() { return operacao; }
    public MotivoAcesso getMotivo() { return motivo; }
    public String getCamposAlterados() { return camposAlterados; }
    public Instant getOcorridoEm() { return ocorridoEm; }
}
