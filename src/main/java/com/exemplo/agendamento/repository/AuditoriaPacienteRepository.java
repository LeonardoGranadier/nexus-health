package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.AuditoriaPaciente;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

public interface AuditoriaPacienteRepository extends Repository<AuditoriaPaciente, Long> {
    AuditoriaPaciente save(AuditoriaPaciente evento);
    Page<AuditoriaPaciente> findByPacienteIdOrderByOcorridoEmDescIdDesc(Long pacienteId, Pageable pageable);
}
