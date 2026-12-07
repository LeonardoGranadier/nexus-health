package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.Medico;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface MedicoRepository extends JpaRepository<Medico, Long> {

    boolean existsByCrmIgnoreCase(String crm);

    boolean existsByEmailIgnoreCase(String email);

    /** SELECT ... FOR UPDATE: serializa agendamentos concorrentes do mesmo médico. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Medico m where m.id = :id")
    Optional<Medico> findByIdParaAtualizacao(@Param("id") Long id);
}
