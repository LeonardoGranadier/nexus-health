package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.IntervaloAtendimento;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface IntervaloAtendimentoRepository extends JpaRepository<IntervaloAtendimento, Long> {

    List<IntervaloAtendimento> findByMedicoId(Long medicoId);

    @Modifying(flushAutomatically = true)
    @Query("delete from IntervaloAtendimento i where i.medicoId = :medicoId")
    int removerDoMedico(@Param("medicoId") Long medicoId);
}
