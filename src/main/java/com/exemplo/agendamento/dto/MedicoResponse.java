package com.exemplo.agendamento.dto;

import com.exemplo.agendamento.domain.Especialidade;
import com.exemplo.agendamento.domain.Medico;

public record MedicoResponse(Long id, String nome, String crm, Especialidade especialidade, String email) {

    public static MedicoResponse de(Medico m) {
        return new MedicoResponse(m.getId(), m.getNome(), m.getCrm(), m.getEspecialidade(), m.getEmail());
    }

    /** Versão para listagens e para quem não é da equipe: e-mail mascarado (nome, CRM e especialidade são públicos). */
    public MedicoResponse mascarado() {
        return new MedicoResponse(id, nome, crm, especialidade, Mascara.email(email));
    }
}
