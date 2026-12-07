package com.exemplo.agendamento.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ConsultaIntegrationTest extends IntegracaoBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void agendaConsultaDe30Minutos() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        OffsetDateTime inicio = daquiADias(5, 9, 0);

        var resultado = agendar(paciente, medico, inicio)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("AGENDADA"))
                .andExpect(jsonPath("$.paciente.id").value(paciente))
                .andExpect(jsonPath("$.medico.id").value(medico));

        long id = idDe(resultado);
        var duracao = jdbc.queryForObject(
                "select extract(epoch from (fim - inicio)) / 60 from consultas where id = ?", Double.class, id);
        assertThat(duracao).isEqualTo(30.0);
    }

    @Test
    void naoPermiteAgendamentoNoPassado() throws Exception {
        OffsetDateTime passado = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES).minusMinutes(1);
        agendar(criarPaciente(), criarMedico(), passado)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Não é permitido agendar consultas no passado"));
    }

    @Test
    void medicoNaoPodeTerConsultasSobrepostas() throws Exception {
        long medico = criarMedico();
        OffsetDateTime inicio = daquiADias(6, 10, 0);
        agendar(criarPaciente(), medico, inicio).andExpect(status().isCreated());

        // começa no meio da consulta existente
        agendar(criarPaciente(), medico, inicio.plusMinutes(15))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("O médico já possui consulta agendada nesse horário"));
        // termina no meio da consulta existente
        agendar(criarPaciente(), medico, inicio.minusMinutes(29)).andExpect(status().isConflict());
        // encostadas (fim == início) são permitidas
        agendar(criarPaciente(), medico, inicio.plusMinutes(30)).andExpect(status().isCreated());
        agendar(criarPaciente(), medico, inicio.minusMinutes(30)).andExpect(status().isCreated());
    }

    @Test
    void pacienteNaoPodeTerDuasConsultasSimultaneas() throws Exception {
        long paciente = criarPaciente();
        OffsetDateTime inicio = daquiADias(7, 11, 0);
        agendar(paciente, criarMedico(), inicio).andExpect(status().isCreated());

        agendar(paciente, criarMedico(), inicio.plusMinutes(10))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("O paciente já possui consulta agendada nesse horário"));
    }

    @Test
    void cancelamentoMantemHistoricoELiberaHorario() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        OffsetDateTime inicio = daquiADias(8, 14, 0);
        long id = idDe(agendar(paciente, medico, inicio).andExpect(status().isCreated()));

        postJson("/api/consultas/" + id + "/cancelamento", "{\"motivo\":\"Remarcação\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADA"))
                .andExpect(jsonPath("$.motivoCancelamento").value("Remarcação"))
                .andExpect(jsonPath("$.canceladaEm").exists());

        // continua no histórico
        mockMvc.perform(get("/api/consultas/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADA"));
        mockMvc.perform(get("/api/consultas").param("pacienteId", String.valueOf(paciente))
                        .param("status", "CANCELADA"))
                .andExpect(jsonPath("$.totalElementos").value(1));

        // horário liberado para novo agendamento
        agendar(paciente, medico, inicio).andExpect(status().isCreated());

        // não cancela duas vezes
        postJson("/api/consultas/" + id + "/cancelamento", "{\"motivo\":\"de novo\"}")
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void naoCancelaComMenosDeDuasHorasDeAntecedencia() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        // Horário alinhado à grade, entre 30 e 90 minutos no futuro.
        OffsetDateTime inicio = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.HOURS).plusMinutes(90);
        long id = idDe(agendar(paciente, medico, inicio).andExpect(status().isCreated()));

        postJson("/api/consultas/" + id + "/cancelamento", "{\"motivo\":\"Imprevisto\"}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail")
                        .value("Cancelamento permitido somente até 2 horas antes do início da consulta"));
    }

    @Test
    void cancelamentoExigeMotivoERetorna404ParaConsultaInexistente() throws Exception {
        postJson("/api/consultas/999999/cancelamento", "{\"motivo\":\"\"}").andExpect(status().isBadRequest());
        postJson("/api/consultas/999999/cancelamento", "{\"motivo\":\"x\"}").andExpect(status().isNotFound());
    }

    @Test
    void agendamentoComMedicoOuPacienteInexistenteRetorna404() throws Exception {
        agendar(criarPaciente(), 999_999, daquiADias(3, 9, 0)).andExpect(status().isNotFound());
        agendar(999_999, criarMedico(), daquiADias(3, 9, 0)).andExpect(status().isNotFound());
    }

    @Test
    void listagemPaginadaComFiltrosEOrdenacao() throws Exception {
        long medico = criarMedico();
        OffsetDateTime base = daquiADias(10, 8, 0);
        for (int i = 4; i >= 0; i--) {
            agendar(criarPaciente(), medico, base.plusMinutes(30L * i)).andExpect(status().isCreated());
        }

        mockMvc.perform(get("/api/consultas")
                        .param("medicoId", String.valueOf(medico))
                        .param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElementos").value(5))
                .andExpect(jsonPath("$.totalPaginas").value(3))
                .andExpect(jsonPath("$.conteudo.length()").value(2))
                .andExpect(jsonPath("$.conteudo[0].inicio").value(base.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)))
                .andExpect(jsonPath("$.ultima").value(false));

        mockMvc.perform(get("/api/consultas")
                        .param("medicoId", String.valueOf(medico))
                        .param("de", base.plusMinutes(60).toString())
                        .param("ate", base.plusMinutes(120).toString()))
                .andExpect(jsonPath("$.totalElementos").value(2));

        mockMvc.perform(get("/api/consultas").param("sort", "campoInexistente"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/consultas").param("status", "QUALQUER"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void bancoRejeitaSobreposicaoMesmoSemPassarPelaAplicacao() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        String sql = """
                insert into consultas (paciente_id, medico_id, inicio, fim, status)
                values (?, ?, now() + interval '20 days', now() + interval '20 days 30 minutes', 'AGENDADA')""";
        jdbc.update(sql, paciente, medico);

        assertThatThrownBy(() -> jdbc.update(sql, criarPaciente(), medico))
                .hasMessageContaining("ex_consultas_medico_sem_sobreposicao");
        assertThatThrownBy(() -> jdbc.update(sql, paciente, criarMedico()))
                .hasMessageContaining("ex_consultas_paciente_sem_sobreposicao");
    }
}
