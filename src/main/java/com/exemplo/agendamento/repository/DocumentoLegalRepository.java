package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.DocumentoLegal;
import com.exemplo.agendamento.domain.TipoDocumentoLegal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface DocumentoLegalRepository extends JpaRepository<DocumentoLegal, Long> {

    boolean existsByTipoAndVersao(TipoDocumentoLegal tipo, String versao);

    boolean existsByTipoAndHashSha256(TipoDocumentoLegal tipo, String hashSha256);

    Page<DocumentoLegal> findByTipo(TipoDocumentoLegal tipo, Pageable pageable);

    /** Versão em vigor de cada tipo: a de maior vigente_desde que já chegou. */
    @Query("""
            select d from DocumentoLegal d
            where d.vigenteDesde = (select max(v.vigenteDesde) from DocumentoLegal v
                                    where v.tipo = d.tipo and v.vigenteDesde <= :agora)
            order by d.tipo""")
    List<DocumentoLegal> findVigentesEm(@Param("agora") Instant agora);

    /** Versões em vigor que o paciente ainda não aceitou. */
    @Query("""
            select d from DocumentoLegal d
            where d.vigenteDesde = (select max(v.vigenteDesde) from DocumentoLegal v
                                    where v.tipo = d.tipo and v.vigenteDesde <= :agora)
              and not exists (select a.id from AceiteDocumentoLegal a
                              where a.documento = d and a.paciente.id = :pacienteId)
            order by d.tipo""")
    List<DocumentoLegal> findPendentesDoPacienteEm(@Param("pacienteId") Long pacienteId,
                                                  @Param("agora") Instant agora);

    /** vigente_desde da versão em vigor do tipo (vazio se nenhuma entrou em vigor). */
    @Query("select max(d.vigenteDesde) from DocumentoLegal d where d.tipo = :tipo and d.vigenteDesde <= :agora")
    Optional<Instant> findVigenciaAtualDoTipo(@Param("tipo") TipoDocumentoLegal tipo, @Param("agora") Instant agora);

    /** Maior vigente_desde do tipo, incluindo versões programadas para o futuro. */
    @Query("select max(d.vigenteDesde) from DocumentoLegal d where d.tipo = :tipo")
    Optional<Instant> findUltimaVigenciaDoTipo(@Param("tipo") TipoDocumentoLegal tipo);
}
