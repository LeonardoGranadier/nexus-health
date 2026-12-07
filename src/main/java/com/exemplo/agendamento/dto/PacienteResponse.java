package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.Paciente;

import java.time.LocalDate;

public record PacienteResponse(Long id, String nome, String cpf, String email, String telefone,
                               LocalDate dataNascimento) {

    public static PacienteResponse de(Paciente p) {
        return new PacienteResponse(p.getId(), p.getNome(), p.getCpf(), p.getEmail(), p.getTelefone(),
                p.getDataNascimento());
    }

    /** Versão para listagens: CPF, e-mail e telefone mascarados. */
    public PacienteResponse mascarado() {
        return new PacienteResponse(id, nome, Mascara.cpf(cpf), Mascara.email(email), Mascara.telefone(telefone),
                dataNascimento);
    }
}
