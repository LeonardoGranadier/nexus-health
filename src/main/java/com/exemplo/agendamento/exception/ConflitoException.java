package com.exemplo.agendamento.exception;

/** Conflito com o estado atual dos dados: horário ocupado, cadastro duplicado (HTTP 409). */
public class ConflitoException extends RuntimeException {

    public ConflitoException(String mensagem) {
        super(mensagem);
    }
}
