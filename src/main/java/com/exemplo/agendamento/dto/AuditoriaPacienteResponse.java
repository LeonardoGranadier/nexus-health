package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.*;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

public record AuditoriaPacienteResponse(Long id, Long pacienteId, Long usuarioId, Papel papel,
                                        OperacaoAuditoria operacao, MotivoAcesso motivo, List<String> camposAlterados,
                                        OffsetDateTime ocorridoEm) {
    public static AuditoriaPacienteResponse de(AuditoriaPaciente evento, ZoneId zona) {
        return new AuditoriaPacienteResponse(evento.getId(), evento.getPacienteId(), evento.getUsuarioId(),
                evento.getPapel(), evento.getOperacao(), evento.getMotivo(),
                evento.getCamposAlterados() == null ? List.of() : List.of(evento.getCamposAlterados().split(",")),
                evento.getOcorridoEm().atZone(zona).toOffsetDateTime());
    }
}
