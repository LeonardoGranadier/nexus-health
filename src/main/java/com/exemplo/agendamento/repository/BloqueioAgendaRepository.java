package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.BloqueioAgenda;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface BloqueioAgendaRepository extends JpaRepository<BloqueioAgenda, Long> {

    /** Bloqueios e férias do médico que cruzam [de, ate). */
    @Query("""
            select b from BloqueioAgenda b
            where b.medicoId = :medicoId and b.inicio < :ate and b.fim > :de
            order by b.inicio, b.id
            """)
    List<BloqueioAgenda> findQueCruzam(@Param("medicoId") Long medicoId,
                                       @Param("de") Instant de,
                                       @Param("ate") Instant ate);

    Optional<BloqueioAgenda> findByIdAndMedicoId(Long id, Long medicoId);
}
