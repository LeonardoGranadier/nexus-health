package com.exemplo.agendamento.domain;

public enum TipoDocumentoLegal {
    TERMOS_DE_USO("Termos de uso"),
    POLITICA_DE_PRIVACIDADE("Política de privacidade");

    private final String descricao;

    TipoDocumentoLegal(String descricao) {
        this.descricao = descricao;
    }

    public String getDescricao() { return descricao; }
}
