package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.TipoDocumentoLegal;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DocumentoLegalRequest(
        @Schema(example = "TERMOS_DE_USO")
        @NotNull TipoDocumentoLegal tipo,

        @Schema(description = "Identificação da versão, única por tipo (letras, números, '.', '-' e '_')",
                example = "2.0")
        @NotBlank @Size(max = 20)
        @Pattern(regexp = "[0-9A-Za-z._-]+", message = "deve conter apenas letras, números, '.', '-' ou '_'")
        String versao,

        @Schema(example = "Termos de Uso da Clínica Exemplo")
        @NotBlank @Size(max = 200) String titulo,

        @Schema(description = "Texto integral do documento. É gravado exatamente como enviado e é a base do hash SHA-256.",
                example = "Texto fictício dos termos de uso da Clínica Exemplo.")
        @NotBlank @Size(max = 100_000) String conteudo
) {
}
