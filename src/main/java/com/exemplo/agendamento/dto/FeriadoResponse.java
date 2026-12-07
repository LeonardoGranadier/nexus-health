package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.Feriado;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDate;
import java.util.List;

public record FeriadoResponse(
        Long id,
        LocalDate data,
        String descricao,
        @Schema(description = "Só no cadastro: consultas já agendadas no dia (médicos com agenda configurada). "
                + "Continuam válidas; cabe à equipe remarcar ou cancelar.")
        @JsonInclude(JsonInclude.Include.NON_NULL)
        List<Long> consultasAfetadas
) {

    public static FeriadoResponse de(Feriado f) {
        return new FeriadoResponse(f.getId(), f.getData(), f.getDescricao(), null);
    }

    public static FeriadoResponse cadastrado(Feriado f, List<Long> consultasAfetadas) {
        return new FeriadoResponse(f.getId(), f.getData(), f.getDescricao(), consultasAfetadas);
    }
}
