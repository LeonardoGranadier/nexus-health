package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.domain.Papel;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DisponibilidadeIntegrationTest extends DisponibilidadeIntegracaoBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void definirAgendaGravaHorasLocaisSemDeslocamentoDeFuso() throws Exception {
        long medico = criarMedico();
        mockMvc.perform(get("/api/medicos/{id}/agenda-semanal", medico))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agendaConfigurada").value(false))
                .andExpect(jsonPath("$.horarios", empty()));

        definirAgenda(mockMvc, medico, AGENDA_PADRAO)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agendaConfigurada").value(true))
                .andExpect(jsonPath("$.fusoHorario").value("America/Sao_Paulo"))
                .andExpect(jsonPath("$.horarios", hasSize(7)))
                .andExpect(jsonPath("$.intervalos", hasSize(14)))
                .andExpect(jsonPath("$.consultasForaDaDisponibilidade", empty()));

        mockMvc.perform(get("/api/medicos/{id}/agenda-semanal", medico))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horarios[0].diaSemana").value("SEGUNDA"))
                .andExpect(jsonPath("$.horarios[0].inicio").value("08:00"))
                .andExpect(jsonPath("$.horarios[0].fim").value("18:00"))
                .andExpect(jsonPath("$.intervalos[0].tipo").value("ALMOCO"))
                .andExpect(jsonPath("$.intervalos[0].inicio").value("12:00"));
        // no banco a hora é a mesma da requisição: TIME não sofre conversão de fuso
        assertThat(jdbc.queryForObject("select distinct hora_inicio from horarios_atendimento where medico_id = ?",
                LocalTime.class, medico)).isEqualTo(LocalTime.of(8, 0));
    }

    @Test
    void redefinirAgendaSubstituiAAnterior() throws Exception {
        long medico = criarMedicoComAgenda();

        definirAgenda(mockMvc, medico, agenda("07:00", "19:00")).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("select count(*) from horarios_atendimento where medico_id = ?",
                Integer.class, medico)).isEqualTo(7);
        assertThat(jdbc.queryForList("select distinct hora_inicio from horarios_atendimento where medico_id = ?",
                LocalTime.class, medico)).containsExactly(LocalTime.of(7, 0));
    }

    @Test
    void agendaInvalidaRetorna422ENaoAlteraNada() throws Exception {
        long medico = criarMedicoComAgenda();

        definirAgenda(mockMvc, medico, """
                {"horarios":[{"diaSemana":"SEGUNDA","inicio":"08:00","fim":"12:00"},
                             {"diaSemana":"SEGUNDA","inicio":"11:00","fim":"14:00"}],"intervalos":[]}""")
                .andExpect(status().isUnprocessableContent());
        definirAgenda(mockMvc, medico, """
                {"horarios":[{"diaSemana":"SEGUNDA","inicio":"08:00","fim":"12:00"}],
                 "intervalos":[{"diaSemana":"TERCA","tipo":"ALMOCO","inicio":"12:00","fim":"13:00"}]}""")
                .andExpect(status().isUnprocessableContent());
        definirAgenda(mockMvc, medico, """
                {"horarios":[{"diaSemana":"SEGUNDA","inicio":"08:00","fim":"08:20"}],"intervalos":[]}""")
                .andExpect(status().isUnprocessableContent());

        assertThat(jdbc.queryForObject("select count(*) from horarios_atendimento where medico_id = ?",
                Integer.class, medico)).isEqualTo(7);
    }

    @Test
    void medicoSemAgendaConfiguradaContinuaSemRestricao() throws Exception {
        long medico = criarMedico();
        long paciente = criarPaciente();

        agendar(paciente, medico, as(diaExclusivo(), 22, 0)).andExpect(status().isCreated());
        LocalDate dia = diaExclusivo();
        mockMvc.perform(get("/api/medicos/{id}/horarios-disponiveis", medico)
                        .param("de", dia.toString()).param("ate", dia.toString()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("O médico ainda não tem agenda de disponibilidade configurada"));
    }

    @Test
    void agendarSoDentroDaDisponibilidade() throws Exception {
        long medico = criarMedicoComAgenda();
        long paciente = criarPaciente();
        LocalDate dia = diaExclusivo();

        agendar(paciente, medico, as(dia, 7, 30))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(FORA_DA_DISPONIBILIDADE + "fora do horário de atendimento"));
        agendar(paciente, medico, as(dia, 17, 45))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(FORA_DA_DISPONIBILIDADE + "fora do horário de atendimento"));
        agendar(paciente, medico, as(dia, 11, 45))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(FORA_DA_DISPONIBILIDADE + "intervalo de almoço"));
        agendar(paciente, medico, as(dia, 15, 0))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(FORA_DA_DISPONIBILIDADE + "intervalo de descanso"));

        agendar(paciente, medico, as(dia, 8, 0)).andExpect(status().isCreated());
        agendar(paciente, medico, as(dia, 11, 30)).andExpect(status().isCreated());
        agendar(paciente, medico, as(dia, 17, 30)).andExpect(status().isCreated());
    }

    @Test
    void horariosDisponiveisSeguemAGradeESomemQuandoOcupados() throws Exception {
        long medico = criarMedicoComAgenda();
        LocalDate dia = diaExclusivo();

        mockMvc.perform(get("/api/medicos/{id}/horarios-disponiveis", medico)
                        .param("de", dia.toString()).param("ate", dia.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.duracaoMinutos").value(30))
                .andExpect(jsonPath("$.horarios", hasSize(17)))
                .andExpect(jsonPath("$.horarios[0].inicio").value(iso(as(dia, 8, 0))))
                .andExpect(jsonPath("$.horarios[*].inicio", not(hasItem(iso(as(dia, 12, 0))))))
                .andExpect(jsonPath("$.horarios[*].inicio", not(hasItem(iso(as(dia, 15, 0))))));

        agendar(criarPaciente(), medico, as(dia, 9, 0)).andExpect(status().isCreated());

        mockMvc.perform(get("/api/medicos/{id}/horarios-disponiveis", medico)
                        .param("de", dia.toString()).param("ate", dia.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horarios", hasSize(16)))
                .andExpect(jsonPath("$.horarios[*].inicio", not(hasItem(iso(as(dia, 9, 0))))));

        mockMvc.perform(get("/api/medicos/{id}/horarios-disponiveis", medico)
                        .param("de", dia.toString()).param("ate", dia.plusDays(31).toString()))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void bloqueioImpedeAgendarERemoverLibera() throws Exception {
        long medico = criarMedicoComAgenda();
        long paciente = criarPaciente();
        LocalDate dia = diaExclusivo();

        long bloqueio = idDe(bloquear(medico, as(dia, 13, 0), as(dia, 14, 0))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tipo").value("BLOQUEIO"))
                .andExpect(jsonPath("$.criadoPor.papel").value("ADMIN")));

        agendar(paciente, medico, as(dia, 13, 30))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(FORA_DA_DISPONIBILIDADE + "agenda bloqueada"));
        mockMvc.perform(get("/api/medicos/{id}/bloqueios", medico)
                        .param("de", dia.toString()).param("ate", dia.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains((int) bloqueio)));

        mockMvc.perform(delete("/api/medicos/{id}/bloqueios/{b}", medico, bloqueio)).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/medicos/{id}/bloqueios/{b}", medico, bloqueio)).andExpect(status().isNotFound());
        agendar(paciente, medico, as(dia, 13, 30)).andExpect(status().isCreated());
    }

    @Test
    void bloqueioQueCruzaConsultaAgendadaRetorna409EPreservaAConsulta() throws Exception {
        long medico = criarMedicoComAgenda();
        LocalDate dia = diaExclusivo();
        long consulta = idDe(agendar(criarPaciente(), medico, as(dia, 10, 0)).andExpect(status().isCreated()));

        bloquear(medico, as(dia, 9, 0), as(dia, 11, 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.consultas", contains((int) consulta)));
        postJson("/api/medicos/" + medico + "/ferias", """
                {"dataInicio":"%s","dataFim":"%s"}""".formatted(dia, dia))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.consultas", contains((int) consulta)));

        assertThat(jdbc.queryForObject("select count(*) from bloqueios_agenda where medico_id = ?",
                Integer.class, medico)).isZero();
        mockMvc.perform(get("/api/consultas/{id}", consulta))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AGENDADA"));
    }

    @Test
    void feriasBloqueiamDiasInteirosNoFuso() throws Exception {
        long medico = criarMedicoComAgenda();
        long paciente = criarPaciente();
        LocalDate dia = diaExclusivo();
        diaExclusivo(); // reserva o dia seguinte, também coberto pelas férias

        postJson("/api/medicos/" + medico + "/ferias", """
                {"dataInicio":"%s","dataFim":"%s","motivo":"Férias fictícias"}""".formatted(dia, dia.plusDays(1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tipo").value("FERIAS"))
                .andExpect(jsonPath("$.inicio").value(iso(as(dia, 0, 0))))
                .andExpect(jsonPath("$.fim").value(iso(as(dia.plusDays(2), 0, 0))));

        agendar(paciente, medico, as(dia, 8, 0))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(FORA_DA_DISPONIBILIDADE + "médico em férias"));
        agendar(paciente, medico, as(dia.plusDays(1), 17, 30)).andExpect(status().isUnprocessableContent());
        mockMvc.perform(get("/api/medicos/{id}/horarios-disponiveis", medico)
                        .param("de", dia.toString()).param("ate", dia.plusDays(1).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horarios", empty()));
    }

    @Test
    void feriadoIncluiConsultaHistoricaQueCruzaMeiaNoite() throws Exception {
        long medico = criarMedico();
        LocalDate dia = diaExclusivo();
        long consulta = idDe(agendar(criarPaciente(), medico, as(dia.minusDays(1), 23, 30)));
        // Simula uma reserva legada da versão anterior à grade obrigatória.
        jdbc.update("update consultas set inicio = ?, fim = ? where id = ?",
                as(dia.minusDays(1), 23, 45), as(dia, 0, 15), consulta);
        definirAgenda(mockMvc, medico, AGENDA_PADRAO).andExpect(status().isOk());
        cadastrarFeriado(dia).andExpect(status().isCreated())
                .andExpect(jsonPath("$.consultasAfetadas", hasItem((int) consulta)));
    }

    @Test
    void feriadoPreservaConsultasExistentesEImpedeNovas() throws Exception {
        long medico = criarMedicoComAgenda();
        long semAgenda = criarMedico();
        LocalDate dia = diaExclusivo();
        long consulta = idDe(agendar(criarPaciente(), medico, as(dia, 10, 0)).andExpect(status().isCreated()));

        long feriado = idDe(cadastrarFeriado(dia)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.consultasAfetadas", hasItem((int) consulta))));
        cadastrarFeriado(dia)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Já existe feriado cadastrado nessa data"));

        agendar(criarPaciente(), medico, as(dia, 11, 0))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(FORA_DA_DISPONIBILIDADE + "feriado (Feriado fictício)"));
        // médico sem agenda configurada não é afetado
        agendar(criarPaciente(), semAgenda, as(dia, 11, 0)).andExpect(status().isCreated());
        mockMvc.perform(get("/api/consultas/{id}", consulta))
                .andExpect(jsonPath("$.status").value("AGENDADA"));
        mockMvc.perform(get("/api/feriados").param("de", dia.toString()).param("ate", dia.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains((int) feriado)))
                .andExpect(jsonPath("$[0].consultasAfetadas").doesNotExist());

        mockMvc.perform(delete("/api/feriados/{id}", feriado)).andExpect(status().isNoContent());
        agendar(criarPaciente(), medico, as(dia, 11, 0)).andExpect(status().isCreated());
    }

    @Test
    void feriadoNoPassadoRetorna422() throws Exception {
        cadastrarFeriado(LocalDate.now(FUSO).minusDays(1)).andExpect(status().isUnprocessableContent());
    }

    @Test
    void definirAgendaPreservaConsultasEApontaAsQueFicaramDeFora() throws Exception {
        long medico = criarMedico();
        LocalDate dia = diaExclusivo();
        long foraDoHorario = idDe(agendar(criarPaciente(), medico, as(dia, 20, 0)).andExpect(status().isCreated()));
        long dentro = idDe(agendar(criarPaciente(), medico, as(dia, 9, 0)).andExpect(status().isCreated()));

        definirAgenda(mockMvc, medico, AGENDA_PADRAO)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consultasForaDaDisponibilidade", contains((int) foraDoHorario)));

        mockMvc.perform(get("/api/consultas/{id}", foraDoHorario)).andExpect(jsonPath("$.status").value("AGENDADA"));
        mockMvc.perform(get("/api/consultas/{id}", dentro)).andExpect(jsonPath("$.status").value("AGENDADA"));
        mockMvc.perform(get("/api/medicos/{id}/agenda-semanal", medico))
                .andExpect(jsonPath("$.consultasForaDaDisponibilidade", contains((int) foraDoHorario)));
    }

    @Test
    void reagendarSoParaHorarioDisponivel() throws Exception {
        long medico = criarMedicoComAgenda();
        LocalDate dia = diaExclusivo();
        long consulta = idDe(agendar(criarPaciente(), medico, as(dia, 9, 0)).andExpect(status().isCreated()));

        reagendar(consulta, as(dia, 12, 30))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(FORA_DA_DISPONIBILIDADE + "intervalo de almoço"));
        reagendar(consulta, as(dia, 14, 0)).andExpect(status().isOk());
    }

    @Test
    void permissoesDoModulo() throws Exception {
        long medico = criarMedicoComAgenda();
        long outroMedico = criarMedicoComAgenda();
        LocalDate dia = diaExclusivo();
        MockMvc comoPaciente = autenticadoComo(Papel.PACIENTE, criarPaciente(), null);
        MockMvc comoMedico = autenticadoComo(Papel.MEDICO, null, medico);
        MockMvc comoRecepcao = autenticadoComo(Papel.RECEPCAO, null, null);
        String bloqueio = """
                {"inicio":"%s","fim":"%s"}""".formatted(as(dia, 16, 0), as(dia, 17, 0));
        String feriado = """
                {"data":"%s","descricao":"Feriado fictício"}""".formatted(dia);

        // paciente: só consulta horários livres e feriados
        definirAgenda(comoPaciente, medico, AGENDA_PADRAO).andExpect(status().isForbidden());
        comoPaciente.perform(get("/api/medicos/{id}/agenda-semanal", medico)).andExpect(status().isForbidden());
        comoPaciente.perform(post("/api/medicos/{id}/bloqueios", medico)
                        .contentType(APPLICATION_JSON).content(bloqueio))
                .andExpect(status().isForbidden());
        comoPaciente.perform(get("/api/medicos/{id}/horarios-disponiveis", medico)
                        .param("de", dia.toString()).param("ate", dia.toString()))
                .andExpect(status().isOk());
        comoPaciente.perform(get("/api/feriados")).andExpect(status().isOk());

        // médico: só a própria agenda
        definirAgenda(comoMedico, medico, agenda("09:00", "17:00")).andExpect(status().isOk());
        definirAgenda(comoMedico, outroMedico, AGENDA_PADRAO).andExpect(status().isForbidden());
        comoMedico.perform(post("/api/medicos/{id}/bloqueios", medico)
                        .contentType(APPLICATION_JSON).content(bloqueio))
                .andExpect(status().isCreated());
        comoMedico.perform(get("/api/medicos/{id}/bloqueios", outroMedico)).andExpect(status().isForbidden());

        // recepção gerencia agendas, mas feriado é só do ADMIN
        definirAgenda(comoRecepcao, outroMedico, agenda("07:00", "17:00")).andExpect(status().isOk());
        comoRecepcao.perform(post("/api/feriados").contentType(APPLICATION_JSON).content(feriado))
                .andExpect(status().isForbidden());
        comoMedico.perform(post("/api/feriados").contentType(APPLICATION_JSON).content(feriado))
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("select count(*) from feriados where data = ?", Integer.class, dia)).isZero();

        // anônimo
        mockMvcAnonimo.perform(get("/api/medicos/{id}/horarios-disponiveis", medico)
                        .param("de", dia.toString()).param("ate", dia.toString()))
                .andExpect(status().isUnauthorized());
        mockMvcAnonimo.perform(get("/api/feriados")).andExpect(status().isUnauthorized());

        assertThat(jdbc.queryForList("select distinct hora_inicio from horarios_atendimento where medico_id = ?",
                LocalTime.class, medico)).containsExactly(LocalTime.of(9, 0));
        mockMvc.perform(get("/api/medicos/{id}/bloqueios", medico))
                .andExpect(jsonPath("$[*].criadoPor.papel", everyItem(is("MEDICO"))));
    }
}
