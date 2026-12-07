package com.exemplo.agendamento.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReagendamentoIntegrationTest extends IntegracaoBase {

    @Autowired
    private JdbcTemplate jdbc;

    private ResultActions reagendar(long consultaId, OffsetDateTime novoInicio, String motivo) throws Exception {
        String corpoMotivo = motivo == null ? "" : ",\"motivo\":\"" + motivo + "\"";
        return postJson("/api/consultas/" + consultaId + "/reagendamento",
                "{\"novoInicio\":\"" + novoInicio + "\"" + corpoMotivo + "}");
    }

    private static String iso(OffsetDateTime dataHora) {
        return dataHora.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    @Test
    void reagendaMantendoIdEPreservandoHistoricoDosHorarios() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        OffsetDateTime original = daquiADias(20, 9, 0);
        OffsetDateTime segundo = daquiADias(21, 10, 0);
        OffsetDateTime terceiro = daquiADias(22, 11, 30);
        long id = idDe(agendar(paciente, medico, original).andExpect(status().isCreated()));

        reagendar(id, segundo, "Paciente pediu outro horário")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.status").value("AGENDADA"))
                .andExpect(jsonPath("$.inicio").value(iso(segundo)))
                .andExpect(jsonPath("$.fim").value(iso(segundo.plusMinutes(30))));
        reagendar(id, terceiro, null).andExpect(status().isOk());

        mockMvc.perform(get("/api/consultas/{id}", id))
                .andExpect(jsonPath("$.inicio").value(iso(terceiro)));
        mockMvc.perform(get("/api/consultas/{id}/historico-horarios", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].inicioAnterior").value(iso(original)))
                .andExpect(jsonPath("$[0].fimAnterior").value(iso(original.plusMinutes(30))))
                .andExpect(jsonPath("$[0].inicioNovo").value(iso(segundo)))
                .andExpect(jsonPath("$[0].motivo").value("Paciente pediu outro horário"))
                .andExpect(jsonPath("$[0].reagendadaEm").exists())
                .andExpect(jsonPath("$[1].inicioAnterior").value(iso(segundo)))
                .andExpect(jsonPath("$[1].inicioNovo").value(iso(terceiro)))
                .andExpect(jsonPath("$[1].motivo").value(nullValue()));

        // continua sendo uma única consulta (não cria outra linha)
        Integer consultas = jdbc.queryForObject(
                "select count(*) from consultas where paciente_id = ?", Integer.class, paciente);
        assertThat(consultas).isEqualTo(1);
    }

    @Test
    void horarioAntigoFicaLivreEONovoFicaOcupado() throws Exception {
        long medico = criarMedico();
        OffsetDateTime original = daquiADias(23, 9, 0);
        OffsetDateTime novo = daquiADias(23, 15, 0);
        long id = idDe(agendar(criarPaciente(), medico, original).andExpect(status().isCreated()));

        reagendar(id, novo, null).andExpect(status().isOk());

        agendar(criarPaciente(), medico, original).andExpect(status().isCreated());
        agendar(criarPaciente(), medico, novo.plusMinutes(10))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("O médico já possui consulta agendada nesse horário"));
    }

    @Test
    void rejeitaDeslocamentoForaDaGrade() throws Exception {
        OffsetDateTime original = daquiADias(24, 9, 0);
        long id = idDe(agendar(criarPaciente(), criarMedico(), original).andExpect(status().isCreated()));

        // Mesmo sem conflito com terceiros, 09:15 está fora da grade.
        reagendar(id, original.plusMinutes(15), null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("O início da consulta deve respeitar a grade de 30 minutos"));
    }

    @Test
    void rejeitaConflitoComOutraConsultaDoMedico() throws Exception {
        long medico = criarMedico();
        OffsetDateTime ocupado = daquiADias(25, 10, 0);
        agendar(criarPaciente(), medico, ocupado).andExpect(status().isCreated());
        OffsetDateTime original = daquiADias(25, 14, 0);
        long id = idDe(agendar(criarPaciente(), medico, original).andExpect(status().isCreated()));

        reagendar(id, ocupado.plusMinutes(20), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("O médico já possui consulta agendada nesse horário"));
        // encostada (fim == início) é permitida
        reagendar(id, ocupado.plusMinutes(30), null).andExpect(status().isOk());
    }

    @Test
    void rejeitaConflitoComOutraConsultaDoPaciente() throws Exception {
        long paciente = criarPaciente();
        OffsetDateTime ocupado = daquiADias(26, 10, 0);
        agendar(paciente, criarMedico(), ocupado).andExpect(status().isCreated());
        long id = idDe(agendar(paciente, criarMedico(), daquiADias(26, 16, 0)).andExpect(status().isCreated()));

        reagendar(id, ocupado, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("O paciente já possui consulta agendada nesse horário"));
        mockMvc.perform(get("/api/consultas/{id}/historico-horarios", id)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void naoReagendaConsultaCancelada() throws Exception {
        OffsetDateTime original = daquiADias(27, 9, 0);
        long id = idDe(agendar(criarPaciente(), criarMedico(), original).andExpect(status().isCreated()));
        postJson("/api/consultas/" + id + "/cancelamento", "{\"motivo\":\"Desistência\"}").andExpect(status().isOk());

        reagendar(id, daquiADias(28, 9, 0), null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Não é permitido reagendar uma consulta cancelada"));
        mockMvc.perform(get("/api/consultas/{id}", id))
                .andExpect(jsonPath("$.status").value("CANCELADA"))
                .andExpect(jsonPath("$.inicio").value(iso(original)));
    }

    @Test
    void naoReagendaComMenosDeDuasHorasDeAntecedencia() throws Exception {
        // Horário alinhado à grade, entre 30 e 90 minutos no futuro.
        OffsetDateTime inicio = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.HOURS).plusMinutes(90);
        long id = idDe(agendar(criarPaciente(), criarMedico(), inicio).andExpect(status().isCreated()));

        reagendar(id, daquiADias(29, 9, 0), null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail")
                        .value("Reagendamento permitido somente até 2 horas antes do início da consulta"));
    }

    @Test
    void rejeitaNovoHorarioNoPassadoOuIgualAoAtual() throws Exception {
        OffsetDateTime original = daquiADias(30, 9, 0);
        long id = idDe(agendar(criarPaciente(), criarMedico(), original).andExpect(status().isCreated()));

        OffsetDateTime passado = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES).minusMinutes(1);
        reagendar(id, passado, null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Não é permitido reagendar para um horário no passado"));
        reagendar(id, original, null).andExpect(status().isUnprocessableContent());
    }

    @Test
    void validacaoE404() throws Exception {
        postJson("/api/consultas/999999/reagendamento", "{}").andExpect(status().isBadRequest());
        reagendar(999_999, daquiADias(31, 9, 0), null).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/consultas/999999/historico-horarios")).andExpect(status().isNotFound());
    }

    @Test
    void bancoImpedeAlterarOuApagarHistorico() throws Exception {
        long id = idDe(agendar(criarPaciente(), criarMedico(), daquiADias(32, 9, 0)).andExpect(status().isCreated()));
        reagendar(id, daquiADias(32, 14, 0), null).andExpect(status().isOk());

        assertThatThrownBy(() -> jdbc.update(
                "update consultas_historico_horarios set motivo = 'x' where consulta_id = ?", id))
                .hasMessageContaining("não pode ser alterado");
        assertThatThrownBy(() -> jdbc.update("delete from consultas_historico_horarios where consulta_id = ?", id))
                .hasMessageContaining("não pode ser alterado");
    }
}
