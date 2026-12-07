package com.exemplo.agendamento.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Horários com segundos ou fração de segundo são rejeitados (400) em vez de truncados. */
class HorarioComSegundosIntegrationTest extends IntegracaoBase {

    @Autowired
    private JdbcTemplate jdbc;

    private ResultActions reagendar(long consultaId, OffsetDateTime novoInicio) throws Exception {
        return postJson("/api/consultas/" + consultaId + "/reagendamento",
                "{\"novoInicio\":\"" + novoInicio + "\"}");
    }

    private int consultasDoMedico(long medico) {
        return jdbc.queryForObject("select count(*) from consultas where medico_id = ?", Integer.class, medico);
    }

    @Test
    void agendamentoComSegundosERejeitado() throws Exception {
        long medico = criarMedico();

        agendar(criarPaciente(), medico, daquiADias(63, 9, 0).withSecond(30))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("inicio")));

        assertThat(consultasDoMedico(medico)).isZero();
    }

    @Test
    void agendamentoComFracaoDeSegundoERejeitado() throws Exception {
        long medico = criarMedico();

        agendar(criarPaciente(), medico, daquiADias(63, 10, 0).withNano(500_000_000))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("inicio")));

        assertThat(consultasDoMedico(medico)).isZero();
    }

    @Test
    void reagendamentoComSegundosERejeitadoEMantemOHorarioOriginal() throws Exception {
        OffsetDateTime original = daquiADias(64, 14, 0);
        long id = idDe(agendar(criarPaciente(), criarMedico(), original).andExpect(status().isCreated()));

        reagendar(id, daquiADias(64, 9, 0).withSecond(1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("novoInicio")));

        mockMvc.perform(get("/api/consultas/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inicio").value(original.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)));
        Integer historico = jdbc.queryForObject(
                "select count(*) from consultas_historico_horarios where consulta_id = ?", Integer.class, id);
        assertThat(historico).isZero();
    }

    @Test
    void horarioEmMinutoExatoContinuaAceito() throws Exception {
        long medico = criarMedico();

        long id = idDe(agendar(criarPaciente(), medico, daquiADias(63, 9, 0)).andExpect(status().isCreated()));
        assertThat(consultasDoMedico(medico)).isEqualTo(1);

        reagendar(id, daquiADias(64, 9, 0)).andExpect(status().isOk());
    }
}
