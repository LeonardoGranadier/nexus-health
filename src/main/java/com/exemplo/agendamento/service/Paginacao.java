package com.exemplo.agendamento.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Paginação determinística: ordenações por campos repetidos (nome, início) podem devolver as linhas empatadas
 * em ordem diferente a cada consulta, fazendo itens pularem ou se repetirem entre páginas.
 * O id entra como último critério de desempate.
 */
final class Paginacao {

    private static final String ID = "id";

    private Paginacao() {
    }

    static Pageable comDesempatePorId(Pageable pageable) {
        if (pageable == null || pageable.isUnpaged() || pageable.getSort().getOrderFor(ID) != null) {
            return pageable;
        }
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                pageable.getSort().and(Sort.by(Sort.Direction.ASC, ID)));
    }
}
