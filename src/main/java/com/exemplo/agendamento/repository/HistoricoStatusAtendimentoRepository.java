package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.HistoricoStatusAtendimento;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface HistoricoStatusAtendimentoRepository extends JpaRepository<HistoricoStatusAtendimento, Long> {

    List<HistoricoStatusAtendimento> findByAtendimentoIdOrderByAlteradoEmAscIdAsc(Long atendimentoId);
}
