package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.HorarioAtendimento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface HorarioAtendimentoRepository extends JpaRepository<HorarioAtendimento, Long> {

    List<HorarioAtendimento> findByMedicoId(Long medicoId);

    /** Exclusão em lote, executada na hora: a agenda nova é inserida logo depois, na mesma transação. */
    @Modifying(flushAutomatically = true)
    @Query("delete from HorarioAtendimento h where h.medicoId = :medicoId")
    int removerDoMedico(@Param("medicoId") Long medicoId);
}
