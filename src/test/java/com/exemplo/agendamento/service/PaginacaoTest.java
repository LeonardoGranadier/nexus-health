package com.exemplo.agendamento.service;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;

class PaginacaoTest {

    @Test
    void acrescentaIdAscendenteDepoisDaOrdenacaoInformada() {
        Pageable resultado = Paginacao.comDesempatePorId(PageRequest.of(2, 20, Sort.by("inicio")));

        assertThat(resultado.getPageNumber()).isEqualTo(2);
        assertThat(resultado.getPageSize()).isEqualTo(20);
        assertThat(resultado.getSort().toList())
                .containsExactly(Sort.Order.asc("inicio"), Sort.Order.asc("id"));
    }

    @Test
    void preservaDirecaoDoCriterioOriginal() {
        Pageable resultado = Paginacao.comDesempatePorId(
                PageRequest.of(1, 5, Sort.by(Sort.Direction.DESC, "nome")));

        assertThat(resultado.getPageNumber()).isEqualTo(1);
        assertThat(resultado.getPageSize()).isEqualTo(5);
        assertThat(resultado.getSort().toList())
                .containsExactly(Sort.Order.desc("nome"), Sort.Order.asc("id"));
    }

    @Test
    void naoDuplicaQuandoJaOrdenaPorId() {
        Pageable porIdAsc = PageRequest.of(0, 10, Sort.by("nome", "id"));
        Pageable porIdDesc = PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "id"));

        assertThat(Paginacao.comDesempatePorId(porIdAsc)).isSameAs(porIdAsc);
        assertThat(Paginacao.comDesempatePorId(porIdDesc)).isSameAs(porIdDesc);
        assertThat(Paginacao.comDesempatePorId(porIdDesc).getSort().toList())
                .containsExactly(Sort.Order.desc("id"));
    }

    @Test
    void semOrdenacaoUsaSomenteId() {
        Pageable resultado = Paginacao.comDesempatePorId(PageRequest.of(0, 10));

        assertThat(resultado.getSort().toList()).containsExactly(Sort.Order.asc("id"));
    }

    @Test
    void naoPaginadoENuloSaoDevolvidosIntactos() {
        Pageable naoPaginado = Pageable.unpaged();

        assertThat(Paginacao.comDesempatePorId(naoPaginado)).isSameAs(naoPaginado);
        assertThat(Paginacao.comDesempatePorId(null)).isNull();
    }
}
