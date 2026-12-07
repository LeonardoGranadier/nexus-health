package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.RegistroProntuario;
import com.exemplo.agendamento.domain.SinaisVitais;
import com.exemplo.agendamento.domain.TipoRegistroProntuario;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.math.BigDecimal;

public record RegistroProntuarioResponse(
        Long id, Long pacienteId, Long atendimentoId, Long medicoId, Long autorId,
        TipoRegistroProntuario tipo, Long registroOriginalId, OffsetDateTime criadoEm,
        String queixaPrincipal, String anamnese, String alergias, Sinais sinaisVitais,
        String hipoteseDiagnostica, String evolucao, String prescricao, String textoAdendo
) {
    public record Sinais(Integer pressaoSistolica, Integer pressaoDiastolica, Integer frequenciaCardiaca,
                         BigDecimal temperatura, BigDecimal peso, BigDecimal altura) {
        static Sinais de(SinaisVitais sinais) {
            return sinais == null ? null : new Sinais(sinais.getPressaoSistolica(), sinais.getPressaoDiastolica(),
                    sinais.getFrequenciaCardiaca(), sinais.getTemperatura(), sinais.getPeso(), sinais.getAltura());
        }
    }

    public static RegistroProntuarioResponse de(RegistroProntuario r, ZoneId zona) {
        return new RegistroProntuarioResponse(r.getId(), r.getPacienteId(), r.getAtendimentoId(), r.getMedicoId(),
                r.getAutorId(), r.getTipo(), r.getRegistroOriginalId(), r.getCriadoEm().atZone(zona).toOffsetDateTime(),
                r.getQueixaPrincipal(), r.getAnamnese(), r.getAlergias(), Sinais.de(r.getSinaisVitais()),
                r.getHipoteseDiagnostica(), r.getEvolucao(), r.getPrescricao(), r.getTextoAdendo());
    }
}
