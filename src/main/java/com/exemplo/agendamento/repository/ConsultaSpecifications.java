package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.Consulta;
import com.exemplo.agendamento.domain.StatusConsulta;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;

public final class ConsultaSpecifications {

    private ConsultaSpecifications() {
    }

    public static Specification<Consulta> filtrar(Long medicoId, Long pacienteId, StatusConsulta status,
                                                  Instant de, Instant ate) {
        return (root, query, cb) -> {
            var predicados = cb.conjunction();
            if (medicoId != null) {
                predicados = cb.and(predicados, cb.equal(root.get("medico").get("id"), medicoId));
            }
            if (pacienteId != null) {
                predicados = cb.and(predicados, cb.equal(root.get("paciente").get("id"), pacienteId));
            }
            if (status != null) {
                predicados = cb.and(predicados, cb.equal(root.get("status"), status));
            }
            if (de != null) {
                predicados = cb.and(predicados, cb.greaterThanOrEqualTo(root.get("inicio"), de));
            }
            if (ate != null) {
                predicados = cb.and(predicados, cb.lessThan(root.get("inicio"), ate));
            }
            return predicados;
        };
    }
}
