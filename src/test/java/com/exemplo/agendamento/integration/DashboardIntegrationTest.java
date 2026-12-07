package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.domain.Papel;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import java.time.LocalDate;
import java.time.ZoneId;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.*;

class DashboardIntegrationTest extends AtendimentoIntegracaoBase {
    private static final String BASE="/api/dashboard";

    @Test
    void operacionalFiltraPacienteEMedicoEContaAtendimentos() throws Exception {
        long paciente=criarPaciente(), medico=criarMedico();
        var inicio=daquiADias(190,9,0);
        long consulta=idDe(agendar(paciente,medico,inicio).andExpect(status().isCreated()));
        agendar(criarPaciente(),criarMedico(),inicio.plusHours(1)).andExpect(status().isCreated());
        var profissional=autenticadoComo(Papel.MEDICO,null,medico);
        long atendimento=idDe(checkin(consulta).andExpect(status().isCreated()));
        acao(profissional,atendimento,"chamar").andExpect(status().isOk());
        acao(profissional,atendimento,"iniciar").andExpect(status().isOk());
        acao(profissional,atendimento,"finalizar").andExpect(status().isOk());
        String de=inicio.toLocalDate().toString(), ate=inicio.toLocalDate().plusDays(1).toString();
        profissional.perform(get(BASE+"/operacional").param("de",de).param("ate",ate))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalConsultas").value(1))
                .andExpect(jsonPath("$.realizadas").value(1));
        var proprio=autenticadoComo(Papel.PACIENTE,paciente,null);
        proprio.perform(get(BASE+"/operacional").param("de",de).param("ate",ate))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalConsultas").value(1));
        mockMvc.perform(get(BASE+"/especialidades").param("de",de).param("ate",ate))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
    }
    @Test
    void financeiroSoAdminETemSerieDiariaECsv() throws Exception {
        LocalDate hoje=LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        String de=hoje.toString(), ate=hoje.plusDays(2).toString();
        mockMvc.perform(get(BASE+"/financeiro").param("de",de).param("ate",ate))
                .andExpect(status().isOk()).andExpect(jsonPath("$.serieDiaria.length()").value(2))
                .andExpect(jsonPath("$.contasAReceber").isNumber());
        mockMvc.perform(get(BASE+"/financeiro.csv").param("de",de).param("ate",ate))
                .andExpect(status().isOk()).andExpect(header().string("Content-Disposition",containsString("financeiro.csv")))
                .andExpect(content().string(containsString("data,receitas,estornos,despesas,saldo")));
        var recepcao=autenticadoComo(Papel.RECEPCAO,null,null);
        recepcao.perform(get(BASE+"/financeiro").param("de",de).param("ate",ate)).andExpect(status().isForbidden());
    }
    @Test
    void ocupacaoMedicoSemGradeRetornaZeroEPeriodoInvalidoRecusado() throws Exception {
        var medico=autenticadoComo(Papel.MEDICO,null,criarMedico());
        String de="2030-01-01", ate="2030-01-02";
        medico.perform(get(BASE+"/ocupacao").param("de",de).param("ate",ate))
                .andExpect(status().isOk()).andExpect(jsonPath("$.vagasConfiguradas").value(0))
                .andExpect(jsonPath("$.vagasOcupadas").value(0));
        mockMvc.perform(get(BASE+"/operacional").param("de",de).param("ate",de))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void ocupacaoDescontaIntervaloEContaConsultaNaGrade() throws Exception {
        long medico=criarMedico();
        var inicio=daquiADias(191,9,0);
        String dia=com.exemplo.agendamento.domain.DiaDaSemana.de(inicio.getDayOfWeek()).name();
        String agenda="""
                {"horarios":[{"diaSemana":"%s","inicio":"09:00","fim":"11:00"}],
                 "intervalos":[{"diaSemana":"%s","tipo":"DESCANSO","inicio":"10:00","fim":"10:30"}]}
                """.formatted(dia,dia);
        mockMvc.perform(put("/api/medicos/{id}/agenda-semanal",medico).contentType(MediaType.APPLICATION_JSON)
                        .content(agenda)).andExpect(status().isOk());
        agendar(criarPaciente(),medico,inicio).andExpect(status().isCreated());
        var profissional=autenticadoComo(Papel.MEDICO,null,medico);
        profissional.perform(get(BASE+"/ocupacao").param("de",inicio.toLocalDate().toString())
                        .param("ate",inicio.toLocalDate().plusDays(1).toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.vagasConfiguradas").value(3))
                .andExpect(jsonPath("$.vagasOcupadas").value(1))
                .andExpect(jsonPath("$.percentual").value(33.33));
    }
}
