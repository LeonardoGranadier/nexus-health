package com.exemplo.agendamento.exception;

import com.exemplo.agendamento.domain.DocumentoLegal;

import java.util.List;
import java.util.stream.Collectors;

/** Paciente sem aceite da versão vigente de algum documento legal (HTTP 422, com a lista de pendências). */
public class AceitePendenteException extends RegraDeNegocioException {

    private final List<Long> documentosPendentes;

    public AceitePendenteException(List<DocumentoLegal> pendentes) {
        super("O paciente precisa aceitar a versão vigente dos documentos legais antes de agendar: "
                + pendentes.stream().map(DocumentoLegal::identificacao).collect(Collectors.joining(", ")));
        this.documentosPendentes = pendentes.stream().map(DocumentoLegal::getId).toList();
    }

    public List<Long> getDocumentosPendentes() {
        return documentosPendentes;
    }
}
