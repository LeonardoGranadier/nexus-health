package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.RegistroProntuario;
import com.exemplo.agendamento.domain.TipoRegistroProntuario;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;
import java.util.Optional;

/** Apenas inserção e leitura; não oferece operações de atualização ou exclusão. */
public interface RegistroProntuarioRepository extends Repository<RegistroProntuario, Long> {
    RegistroProntuario save(RegistroProntuario registro);
    Optional<RegistroProntuario> findById(Long id);
    boolean existsByAtendimentoIdAndTipo(Long atendimentoId, TipoRegistroProntuario tipo);
    boolean existsByPacienteIdAndMedicoId(Long pacienteId, Long medicoId);
    Page<RegistroProntuario> findByPacienteIdOrderByCriadoEmDescIdDesc(Long pacienteId, Pageable pageable);
    Page<RegistroProntuario> findByPacienteIdAndMedicoIdOrderByCriadoEmDescIdDesc(
            Long pacienteId, Long medicoId, Pageable pageable);
}
