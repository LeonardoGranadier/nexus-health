package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.TipoNotificacao;
import java.time.OffsetDateTime;

public record NotificacaoResponse(Long id, Long consultaId, TipoNotificacao tipo, String mensagem,
                                  OffsetDateTime inicioConsulta, OffsetDateTime entregueEm, OffsetDateTime lidaEm) {}
