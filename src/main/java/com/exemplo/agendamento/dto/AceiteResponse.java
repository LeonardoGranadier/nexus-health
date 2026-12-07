package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.AceiteDocumentoLegal;
import com.exemplo.agendamento.domain.DocumentoLegal;
import com.exemplo.agendamento.domain.TipoDocumentoLegal;
import com.exemplo.agendamento.domain.ModalidadeAceite;

import java.time.OffsetDateTime;
import java.time.ZoneId;

public record AceiteResponse(
        Long id,
        Long pacienteId,
        Long documentoId,
        TipoDocumentoLegal tipo,
        String versao,
        String hashSha256,
        OffsetDateTime aceitoEm,
        ResponsavelResponse registradoPor,
        ModalidadeAceite modalidade
) {

    public AceiteResponse(Long id, Long pacienteId, Long documentoId, TipoDocumentoLegal tipo, String versao,
                          String hashSha256, OffsetDateTime aceitoEm) {
        this(id, pacienteId, documentoId, tipo, versao, hashSha256, aceitoEm, null, null);
    }

    public static AceiteResponse de(AceiteDocumentoLegal a, Long pacienteId, ZoneId zona) {
        DocumentoLegal d = a.getDocumento();
        return new AceiteResponse(a.getId(), pacienteId, d.getId(), d.getTipo(), d.getVersao(), a.getHashSha256(),
                a.getAceitoEm().atZone(zona).toOffsetDateTime(),
                ResponsavelResponse.de(a.getRegistradoPorId(), a.getRegistradoPorPapel()), a.getModalidade());
    }
}
