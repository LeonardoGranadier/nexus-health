package com.exemplo.agendamento.domain;

import com.exemplo.agendamento.exception.RegraDeNegocioException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/**
 * Aceite de uma versão de documento legal por um paciente. Registro permanente: não é alterado nem excluído
 * (entidade imutável, repositório sem operações de escrita além de salvar e trigger da V4 no banco).
 */
@Entity
@Immutable
@Table(name = "aceites_documentos_legais")
public class AceiteDocumentoLegal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "paciente_id", nullable = false, updatable = false)
    private Paciente paciente;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "documento_id", nullable = false, updatable = false)
    private DocumentoLegal documento;

    /** Cópia do hash do texto aceito; a FK composta da V4 garante que é o hash do documento. */
    @Column(name = "hash_sha256", nullable = false, length = 64, updatable = false)
    private String hashSha256;

    @Column(name = "aceito_em", nullable = false, updatable = false)
    private Instant aceitoEm;

    @Column(name = "registrado_por_id", updatable = false)
    private Long registradoPorId;
    @Enumerated(EnumType.STRING)
    @Column(name = "registrado_por_papel", length = 20, updatable = false)
    private Papel registradoPorPapel;
    @Enumerated(EnumType.STRING)
    @Column(length = 20, updatable = false)
    private ModalidadeAceite modalidade;

    protected AceiteDocumentoLegal() {
    }

    private AceiteDocumentoLegal(Paciente paciente, DocumentoLegal documento, Instant aceitoEm) {
        this.paciente = paciente;
        this.documento = documento;
        this.hashSha256 = documento.getHashSha256();
        this.aceitoEm = aceitoEm;
    }

    /**
     * Só a versão em vigor ou uma versão já publicada com vigência futura podem ser aceitas.
     *
     * @param vigenciaAtualDoTipo {@code vigente_desde} da versão em vigor do mesmo tipo ({@code null} se nenhuma)
     */
    public static AceiteDocumentoLegal registrar(Paciente paciente, DocumentoLegal documento,
                                                 Instant agora, Instant vigenciaAtualDoTipo) {
        switch (documento.situacaoEm(agora, vigenciaAtualDoTipo)) {
            case RASCUNHO -> throw new RegraDeNegocioException(
                    documento.identificacao() + " ainda não foi publicada e não pode ser aceita");
            case SUBSTITUIDA -> throw new RegraDeNegocioException(
                    documento.identificacao() + " foi substituída por uma versão mais nova e não pode mais ser aceita");
            case VIGENTE, PROGRAMADA -> {
                // pode ser aceita
            }
        }
        return new AceiteDocumentoLegal(paciente, documento, agora);
    }

    public static AceiteDocumentoLegal registrar(Paciente paciente, DocumentoLegal documento,
                                                 Instant agora, Instant vigenciaAtualDoTipo, Responsavel autor) {
        AceiteDocumentoLegal aceite = registrar(paciente, documento, agora, vigenciaAtualDoTipo);
        if (autor.papel() == Papel.MEDICO) {
            throw new RegraDeNegocioException("Médico não registra aceite");
        }
        aceite.registradoPorId = autor.usuarioId();
        aceite.registradoPorPapel = autor.papel();
        aceite.modalidade = autor.papel() == Papel.PACIENTE ? ModalidadeAceite.PROPRIO : ModalidadeAceite.ASSISTIDO;
        return aceite;
    }

    public Long getId() { return id; }
    public Paciente getPaciente() { return paciente; }
    public DocumentoLegal getDocumento() { return documento; }
    public String getHashSha256() { return hashSha256; }
    public Instant getAceitoEm() { return aceitoEm; }
    public Long getRegistradoPorId() { return registradoPorId; }
    public Papel getRegistradoPorPapel() { return registradoPorPapel; }
    public ModalidadeAceite getModalidade() { return modalidade; }
}
