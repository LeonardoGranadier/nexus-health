package com.exemplo.agendamento.integration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regressão: horas da agenda (TIME) e datas de feriado (DATE) não podem depender do fuso padrão da JVM. Com
 * {@code hibernate.jdbc.time_zone=UTC}, o mapeamento padrão do Hibernate gravava 08:00 como 11:00 numa JVM em
 * America/Sao_Paulo. Cada caso troca o fuso padrão da JVM só durante o teste (a suíte não roda em paralelo).
 * Asia/Tokyo cobre o deslocamento positivo (a hora dá a volta na meia-noite).
 */
class DisponibilidadeFusoDaJvmIntegrationTest extends DisponibilidadeIntegracaoBase {

    private static final TimeZone FUSO_ORIGINAL = TimeZone.getDefault();

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void restaurarFusoDaJvm() {
        TimeZone.setDefault(FUSO_ORIGINAL);
    }

    @ParameterizedTest(name = "JVM em {0}")
    @ValueSource(strings = {"UTC", "America/Sao_Paulo", "Asia/Tokyo"})
    void agendaGravaELeHorasLocaisSemDeslocamento(String fusoDaJvm) throws Exception {
        TimeZone.setDefault(TimeZone.getTimeZone(fusoDaJvm));
        long medico = criarMedico();

        definirAgenda(mockMvc, medico, AGENDA_PADRAO).andExpect(status().isOk());

        assertThat(jdbc.queryForList("select distinct hora_inicio from horarios_atendimento where medico_id = ?",
                LocalTime.class, medico)).containsExactly(LocalTime.of(8, 0));
        assertThat(jdbc.queryForList("select distinct hora_fim from horarios_atendimento where medico_id = ?",
                LocalTime.class, medico)).containsExactly(LocalTime.of(18, 0));
        assertThat(jdbc.queryForList("""
                        select distinct hora_inicio from intervalos_atendimento
                        where medico_id = ? and tipo = 'ALMOCO'""",
                LocalTime.class, medico)).containsExactly(LocalTime.of(12, 0));

        mockMvc.perform(get("/api/medicos/{id}/agenda-semanal", medico))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horarios[0].inicio").value("08:00"))
                .andExpect(jsonPath("$.horarios[0].fim").value("18:00"))
                .andExpect(jsonPath("$.intervalos[0].inicio").value("12:00"))
                .andExpect(jsonPath("$.intervalos[0].fim").value("13:00"));

        LocalDate dia = diaExclusivo();
        mockMvc.perform(get("/api/medicos/{id}/horarios-disponiveis", medico)
                        .param("de", dia.toString()).param("ate", dia.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horarios[0].inicio").value(iso(as(dia, 8, 0))));
    }

    @ParameterizedTest(name = "JVM em {0}")
    @ValueSource(strings = {"UTC", "America/Sao_Paulo", "Asia/Tokyo"})
    void horaGravadaDiretoNoBancoELidaSemDeslocamento(String fusoDaJvm) throws Exception {
        long medico = criarMedicoComAgenda();
        jdbc.update("update horarios_atendimento set hora_inicio = time '07:30' where medico_id = ?", medico);

        TimeZone.setDefault(TimeZone.getTimeZone(fusoDaJvm));

        mockMvc.perform(get("/api/medicos/{id}/agenda-semanal", medico))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horarios[0].inicio").value("07:30"));
    }

    @ParameterizedTest(name = "JVM em {0}")
    @ValueSource(strings = {"UTC", "America/Sao_Paulo", "Asia/Tokyo"})
    void feriadoGravaADataInformada(String fusoDaJvm) throws Exception {
        TimeZone.setDefault(TimeZone.getTimeZone(fusoDaJvm));
        LocalDate dia = diaExclusivo();

        cadastrarFeriado(dia).andExpect(status().isCreated());

        assertThat(jdbc.queryForObject("select count(*) from feriados where data = ?", Integer.class, dia))
                .isEqualTo(1);
        mockMvc.perform(get("/api/feriados").param("de", dia.toString()).param("ate", dia.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].data").value(dia.toString()));
    }
}
