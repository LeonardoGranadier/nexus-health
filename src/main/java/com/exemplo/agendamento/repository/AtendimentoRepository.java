package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.Atendimento;
import com.exemplo.agendamento.domain.Consulta;
import com.exemplo.agendamento.domain.StatusAtendimento;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AtendimentoRepository extends JpaRepository<Atendimento, Long> {

    boolean existsByConsultaId(Long consultaId);

    /** Outro atendimento do médico já em andamento? (a regra também é garantida pelo índice único parcial da V7) */
    boolean existsByMedicoIdAndStatusAndIdNot(Long medicoId, StatusAtendimento status, Long id);

    boolean existsByMedicoIdAndStatusIn(Long medicoId, Collection<StatusAtendimento> status);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("""
            select a from Atendimento a
            where a.medicoId = :medicoId and a.consulta.paciente.id = :pacienteId and a.status = :status
            """)
    Optional<Atendimento> findVinculoAssistencial(@Param("medicoId") Long medicoId, @Param("pacienteId") Long pacienteId,
                                                @Param("status") StatusAtendimento status);

    @Query("""
            select a from Atendimento a
            join fetch a.consulta c
            join fetch c.paciente
            join fetch c.medico
            where a.medicoId = :medicoId and c.inicio < :de and a.status in :status
            order by c.inicio, a.checkinEm, a.id
            """)
    List<Atendimento> findPendentesAnteriores(@Param("medicoId") Long medicoId,
                                              @Param("de") Instant de,
                                              @Param("status") Collection<StatusAtendimento> status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Atendimento a where a.id = :id")
    Optional<Atendimento> findByIdParaAtualizacao(@Param("id") Long id);

    @EntityGraph(attributePaths = {"consulta", "consulta.paciente", "consulta.medico"})
    @Query("select a from Atendimento a where a.id = :id")
    Optional<Atendimento> findDetalhadoById(@Param("id") Long id);

    /**
     * Fila do médico: atendimentos das consultas que começam em [de, ate), pelo horário da consulta e, no empate,
     * pela hora do check-in. Já traz consulta, paciente e médico (sem N+1).
     */
    @Query("""
            select a from Atendimento a
            join fetch a.consulta c
            join fetch c.paciente
            join fetch c.medico
            where a.medicoId = :medicoId
              and c.inicio >= :de and c.inicio < :ate
              and a.status in :status
            order by c.inicio, a.checkinEm, a.id
            """)
    List<Atendimento> findFila(@Param("medicoId") Long medicoId,
                               @Param("de") Instant de,
                               @Param("ate") Instant ate,
                               @Param("status") Collection<StatusAtendimento> status);

    /** Consultas AGENDADAS do médico que começam em [de, ate) e ainda não têm check-in (status AGENDADO na fila). */
    @Query("""
            select c from Consulta c
            join fetch c.paciente
            join fetch c.medico
            where c.medico.id = :medicoId
              and c.status = com.exemplo.agendamento.domain.StatusConsulta.AGENDADA
              and c.inicio >= :de and c.inicio < :ate
              and not exists (select 1 from Atendimento a where a.consulta = c)
            order by c.inicio, c.id
            """)
    List<Consulta> findAgendadasSemCheckin(@Param("medicoId") Long medicoId,
                                           @Param("de") Instant de,
                                           @Param("ate") Instant ate);

    /**
     * Primeiro paciente AGUARDANDO na fila do médico em [de, ate), já travado.
     * O índice parcial da V9 impede duas chamadas simultâneas.
     */
    @Query(value = """
            select a.* from atendimentos a
            join consultas c on c.id = a.consulta_id
            where a.medico_id = :medicoId
              and a.status = 'AGUARDANDO'
              and c.inicio >= :de and c.inicio < :ate
            order by c.inicio, a.checkin_em, a.id
            limit 1
            for update of a
            """, nativeQuery = true)
    Optional<Atendimento> findProximoAguardandoParaChamar(@Param("medicoId") Long medicoId,
                                                         @Param("de") Instant de,
                                                         @Param("ate") Instant ate);
}
