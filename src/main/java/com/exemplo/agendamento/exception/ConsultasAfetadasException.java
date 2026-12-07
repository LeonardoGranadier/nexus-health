package com.exemplo.agendamento.exception;

import java.util.List;

/** Operação na agenda recusada porque atingiria consultas já agendadas (HTTP 409, com os ids). */
public class ConsultasAfetadasException extends ConflitoException {

    private final List<Long> consultas;

    public ConsultasAfetadasException(String mensagem, List<Long> consultas) {
        super(mensagem);
        this.consultas = List.copyOf(consultas);
    }

    public List<Long> getConsultas() {
        return consultas;
    }
}
