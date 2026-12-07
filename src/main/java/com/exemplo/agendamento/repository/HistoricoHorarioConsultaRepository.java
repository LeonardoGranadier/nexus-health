package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.HistoricoHorarioConsulta;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface HistoricoHorarioConsultaRepository extends JpaRepository<HistoricoHorarioConsulta, Long> {

    List<HistoricoHorarioConsulta> findByConsultaIdOrderByReagendadaEmAscIdAsc(Long consultaId);
}
