package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.Consulta;
import com.exemplo.agendamento.domain.IntervaloOcupado;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ConsultaRepository extends JpaRepository<Consulta, Long>, JpaSpecificationExecutor<Consulta> {

    /*
     * Consultas de conflito: mesma expressão das exclusion constraints da V2
     * (medico_id/paciente_id =, tstzrange(inicio, fim, '[)') &&, status = 'AGENDADA'), para o planner usar os
     * índices GiST parciais que já existem e buscar só intervalos que cruzam o pedido. EXISTS para na primeira
     * linha encontrada. Os parâmetros são convertidos explicitamente para timestamptz: a comparação não depende
     * do fuso da sessão.
     */

    /** Existe consulta AGENDADA do médico cujo intervalo [inicio, fim) cruza o intervalo informado? */
    @Query(nativeQuery = true, value = """
            select exists (
                select 1 from consultas c
                where c.medico_id = :medicoId
                  and c.status = 'AGENDADA'
                  and tstzrange(c.inicio, c.fim, '[)')
                      && tstzrange(cast(:inicio as timestamptz), cast(:fim as timestamptz), '[)'))
            """)
    boolean existeConflitoDoMedico(@Param("medicoId") Long medicoId,
                                   @Param("inicio") Instant inicio,
                                   @Param("fim") Instant fim);

    @Query(nativeQuery = true, value = """
            select exists (
                select 1 from consultas c
                where c.paciente_id = :pacienteId
                  and c.status = 'AGENDADA'
                  and tstzrange(c.inicio, c.fim, '[)')
                      && tstzrange(cast(:inicio as timestamptz), cast(:fim as timestamptz), '[)'))
            """)
    boolean existeConflitoDoPaciente(@Param("pacienteId") Long pacienteId,
                                     @Param("inicio") Instant inicio,
                                     @Param("fim") Instant fim);

    /** Mesma regra de conflito, desconsiderando a própria consulta (usado no reagendamento). */
    @Query(nativeQuery = true, value = """
            select exists (
                select 1 from consultas c
                where c.medico_id = :medicoId
                  and c.id <> :consultaId
                  and c.status = 'AGENDADA'
                  and tstzrange(c.inicio, c.fim, '[)')
                      && tstzrange(cast(:inicio as timestamptz), cast(:fim as timestamptz), '[)'))
            """)
    boolean existeConflitoDoMedicoIgnorandoConsulta(@Param("medicoId") Long medicoId,
                                                    @Param("inicio") Instant inicio,
                                                    @Param("fim") Instant fim,
                                                    @Param("consultaId") Long consultaId);

    @Query(nativeQuery = true, value = """
            select exists (
                select 1 from consultas c
                where c.paciente_id = :pacienteId
                  and c.id <> :consultaId
                  and c.status = 'AGENDADA'
                  and tstzrange(c.inicio, c.fim, '[)')
                      && tstzrange(cast(:inicio as timestamptz), cast(:fim as timestamptz), '[)'))
            """)
    boolean existeConflitoDoPacienteIgnorandoConsulta(@Param("pacienteId") Long pacienteId,
                                                      @Param("inicio") Instant inicio,
                                                      @Param("fim") Instant fim,
                                                      @Param("consultaId") Long consultaId);

    /**
     * Só os ids de médico e paciente, sem carregar a entidade no contexto de persistência:
     * permite travar médico e paciente antes da consulta (mesma ordem de locks do agendamento).
     */
    @Query("""
            select new com.exemplo.agendamento.repository.ParticipantesConsulta(c.medico.id, c.paciente.id)
            from Consulta c where c.id = :id
            """)
    Optional<ParticipantesConsulta> findParticipantesById(@Param("id") Long id);

    /** Consultas AGENDADAS do médico que cruzam [de, ate), só id e intervalo (cálculo de disponibilidade). */
    @Query("""
            select new com.exemplo.agendamento.domain.IntervaloOcupado(c.id, c.inicio, c.fim)
            from Consulta c
            where c.medico.id = :medicoId
              and c.status = com.exemplo.agendamento.domain.StatusConsulta.AGENDADA
              and c.inicio < :ate and c.fim > :de
            order by c.inicio, c.id
            """)
    List<IntervaloOcupado> findAgendadasDoMedico(@Param("medicoId") Long medicoId,
                                                 @Param("de") Instant de,
                                                 @Param("ate") Instant ate);

    /** Consultas AGENDADAS do médico que começam depois de {@code apos}. */
    @Query("""
            select new com.exemplo.agendamento.domain.IntervaloOcupado(c.id, c.inicio, c.fim)
            from Consulta c
            where c.medico.id = :medicoId
              and c.status = com.exemplo.agendamento.domain.StatusConsulta.AGENDADA
              and c.inicio > :apos
            order by c.inicio, c.id
            """)
    List<IntervaloOcupado> findAgendadasFuturasDoMedico(@Param("medicoId") Long medicoId,
                                                        @Param("apos") Instant apos);

    /** Ids das consultas AGENDADAS que sobrepõem [de, ate) de médicos com agenda configurada. */
    @Query("""
            select c.id from Consulta c
            where c.medico.agendaConfigurada = true
              and c.status = com.exemplo.agendamento.domain.StatusConsulta.AGENDADA
              and c.inicio < :ate and c.fim > :de
            order by c.inicio, c.id
            """)
    List<Long> findIdsAgendadasComAgendaConfigurada(@Param("de") Instant de, @Param("ate") Instant ate);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Consulta c where c.id = :id")
    Optional<Consulta> findByIdParaAtualizacao(@Param("id") Long id);

    @EntityGraph(attributePaths = {"paciente", "medico"})
    @Query("select c from Consulta c where c.id = :id")
    Optional<Consulta> findDetalhadaById(@Param("id") Long id);

    /** Listagem paginada já trazendo paciente e médico (evita N+1). */
    @Override
    @EntityGraph(attributePaths = {"paciente", "medico"})
    Page<Consulta> findAll(Specification<Consulta> spec, Pageable pageable);
}
