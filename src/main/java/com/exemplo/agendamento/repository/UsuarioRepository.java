package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.Usuario;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

    Optional<Usuario> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByPacienteId(Long pacienteId);

    boolean existsByMedicoId(Long medicoId);

    boolean existsByPapel(Papel papel);
}
