package com.exemplo.agendamento.domain;

import com.exemplo.agendamento.exception.ConflitoException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;

/**
 * Versão de um documento legal. Conteúdo, versão e hash são imutáveis; a vigência é definida uma única vez
 * (trigger da V4 garante o mesmo no banco).
 */
@Entity
@Table(name = "documentos_legais")
public class DocumentoLegal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40, updatable = false)
    private TipoDocumentoLegal tipo;

    @Column(nullable = false, length = 20, updatable = false)
    private String versao;

    @Column(nullable = false, length = 200, updatable = false)
    private String titulo;

    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String conteudo;

    @Column(name = "hash_sha256", nullable = false, length = 64, updatable = false)
    private String hashSha256;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private Instant criadoEm;

    @Column(name = "vigente_desde")
    private Instant vigenteDesde;

    protected DocumentoLegal() {
    }

    public DocumentoLegal(TipoDocumentoLegal tipo, String versao, String titulo, String conteudo, Instant criadoEm) {
        this.tipo = tipo;
        this.versao = versao;
        this.titulo = titulo;
        this.conteudo = conteudo;
        this.hashSha256 = sha256(conteudo);
        this.criadoEm = criadoEm;
    }

    /** SHA-256 do texto em UTF-8, em hexadecimal minúsculo (o mesmo que o CHECK da V4 calcula no banco). */
    public static String sha256(String texto) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível na JVM", e);
        }
    }

    /** Define quando a versão entra em vigor. Só pode ser feito uma vez. */
    public void ativar(Instant vigenteDesde) {
        if (this.vigenteDesde != null) {
            throw new ConflitoException("A versão " + versao + " já foi ativada");
        }
        this.vigenteDesde = vigenteDesde;
    }

    /**
     * @param vigenciaAtualDoTipo {@code vigente_desde} da versão em vigor do mesmo tipo em {@code agora}
     *                            ({@code null} se nenhuma estiver em vigor)
     */
    public SituacaoDocumentoLegal situacaoEm(Instant agora, Instant vigenciaAtualDoTipo) {
        if (vigenteDesde == null) {
            return SituacaoDocumentoLegal.RASCUNHO;
        }
        if (vigenteDesde.isAfter(agora)) {
            return SituacaoDocumentoLegal.PROGRAMADA;
        }
        return vigenteDesde.equals(vigenciaAtualDoTipo)
                ? SituacaoDocumentoLegal.VIGENTE
                : SituacaoDocumentoLegal.SUBSTITUIDA;
    }

    /** Ex.: "Termos de uso (versão 2.0)". */
    public String identificacao() {
        return tipo.getDescricao() + " (versão " + versao + ")";
    }

    public Long getId() { return id; }
    public TipoDocumentoLegal getTipo() { return tipo; }
    public String getVersao() { return versao; }
    public String getTitulo() { return titulo; }
    public String getConteudo() { return conteudo; }
    public String getHashSha256() { return hashSha256; }
    public Instant getCriadoEm() { return criadoEm; }
    public Instant getVigenteDesde() { return vigenteDesde; }
}
