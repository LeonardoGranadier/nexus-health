package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.security.PoliticaDeSenha;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class SenhaForteValidator implements ConstraintValidator<SenhaForte, UsuarioRequest> {

    @Override
    public boolean isValid(UsuarioRequest request, ConstraintValidatorContext contexto) {
        if (request == null || request.senha() == null || request.senha().length() < PoliticaDeSenha.TAMANHO_MINIMO
                || request.senha().length() > PoliticaDeSenha.TAMANHO_MAXIMO) {
            return true;
        }
        return PoliticaDeSenha.violacao(request.senha(), request.email())
                .map(motivo -> {
                    contexto.disableDefaultConstraintViolation();
                    contexto.buildConstraintViolationWithTemplate(motivo.replace("{", "\\{").replace("$", "\\$"))
                            .addPropertyNode("senha")
                            .addConstraintViolation();
                    return false;
                })
                .orElse(true);
    }
}
