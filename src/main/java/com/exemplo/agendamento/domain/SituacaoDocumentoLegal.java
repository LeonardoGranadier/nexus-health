package com.exemplo.agendamento.domain;

/** Situação de uma versão num dado instante; calculada, não gravada. */
public enum SituacaoDocumentoLegal {
    /** Cadastrada, ainda sem data de vigência. */
    RASCUNHO,
    /** Ativada com vigência futura. */
    PROGRAMADA,
    /** Versão em vigor do seu tipo. */
    VIGENTE,
    /** Esteve em vigor e foi substituída por uma versão mais nova. */
    SUBSTITUIDA
}
