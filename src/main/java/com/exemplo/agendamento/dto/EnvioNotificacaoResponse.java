package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.EstadoNotificacao;
import com.exemplo.agendamento.domain.TipoNotificacao;
import java.time.OffsetDateTime;

public record EnvioNotificacaoResponse(Long id, Long consultaId, Long pacienteId, TipoNotificacao tipo,
                                       EstadoNotificacao estado, int tentativas, OffsetDateTime disponivelEm,
                                       OffsetDateTime processadoEm, String erroCodigo) {}
