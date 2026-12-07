package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.AceiteDocumentoLegal;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** Aceites são permanentes: o repositório só expõe inclusão e leitura (sem update/delete). */
public interface AceiteDocumentoLegalRepository extends Repository<AceiteDocumentoLegal, Long> {

    AceiteDocumentoLegal saveAndFlush(AceiteDocumentoLegal aceite);

    Optional<AceiteDocumentoLegal> findByPacienteIdAndDocumentoId(Long pacienteId, Long documentoId);

    @Query("""
            select a from AceiteDocumentoLegal a join fetch a.documento
            where a.paciente.id = :pacienteId
            order by a.aceitoEm, a.id""")
    List<AceiteDocumentoLegal> findHistoricoDoPaciente(@Param("pacienteId") Long pacienteId);
}
