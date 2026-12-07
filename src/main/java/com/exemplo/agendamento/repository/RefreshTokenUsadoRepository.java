package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.RefreshTokenUsado;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RefreshTokenUsadoRepository extends JpaRepository<RefreshTokenUsado, String> {
}
