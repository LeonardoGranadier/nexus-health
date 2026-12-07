package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.DocumentoLegal;
import com.exemplo.agendamento.domain.SituacaoDocumentoLegal;
import com.exemplo.agendamento.domain.TipoDocumentoLegal;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;

public record DocumentoLegalResponse(
        Long id,
        TipoDocumentoLegal tipo,
        String versao,
        String titulo,
        String conteudo,
        String hashSha256,
        OffsetDateTime criadoEm,
        OffsetDateTime vigenteDesde,
        SituacaoDocumentoLegal situacao
) {

    public static DocumentoLegalResponse de(DocumentoLegal d, SituacaoDocumentoLegal situacao, ZoneId zona) {
        return new DocumentoLegalResponse(d.getId(), d.getTipo(), d.getVersao(), d.getTitulo(), d.getConteudo(),
                d.getHashSha256(), emZona(d.getCriadoEm(), zona), emZona(d.getVigenteDesde(), zona), situacao);
    }

    private static OffsetDateTime emZona(Instant instante, ZoneId zona) {
        return instante == null ? null : instante.atZone(zona).toOffsetDateTime();
    }
}
