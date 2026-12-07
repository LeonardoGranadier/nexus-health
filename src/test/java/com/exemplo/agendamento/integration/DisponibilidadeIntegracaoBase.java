package com.exemplo.agendamento.integration;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicInteger;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Apoio dos testes de integração da disponibilidade médica. Feriados valem para todos os médicos com agenda
 * configurada, então cada teste usa um dia futuro só dele ({@link #diaExclusivo()}) para não interferir nos demais.
 */
abstract class DisponibilidadeIntegracaoBase extends IntegracaoBase {

    protected static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    protected static final ZoneOffset OFFSET = ZoneOffset.ofHours(-3);
    protected static final String FORA_DA_DISPONIBILIDADE = "O horário está fora da disponibilidade do médico: ";

    /** Dias bem à frente do relógio real, um por chamada, compartilhado entre as classes da mesma JVM. */
    private static final AtomicInteger PROXIMO_DIA = new AtomicInteger(60);

    /**
     * Agenda igual nos sete dias: 08:00–18:00, almoço 12:00–13:00 e descanso 15:00–15:30. Livres por dia:
     * 08:00–11:30 (8), 13:00–14:30 (4) e 15:30–17:30 (5), total de 17 horários de 30 minutos.
     */
    protected static final String AGENDA_PADRAO = agenda("08:00", "18:00");

    protected static LocalDate diaExclusivo() {
        return LocalDate.now(FUSO).plusDays(PROXIMO_DIA.getAndIncrement());
    }

    protected static OffsetDateTime as(LocalDate dia, int hora, int minuto) {
        return dia.atTime(LocalTime.of(hora, minuto)).atOffset(OFFSET);
    }

    /** Como a API serializa instantes: sempre com segundos ("2030-01-07T08:00:00-03:00"). */
    protected static String iso(OffsetDateTime instante) {
        return instante.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    protected static String agenda(String inicio, String fim) {
        String[] dias = {"SEGUNDA", "TERCA", "QUARTA", "QUINTA", "SEXTA", "SABADO", "DOMINGO"};
        StringBuilder horarios = new StringBuilder();
        StringBuilder intervalos = new StringBuilder();
        for (String dia : dias) {
            if (!horarios.isEmpty()) {
                horarios.append(',');
                intervalos.append(',');
            }
            horarios.append("""
                    {"diaSemana":"%s","inicio":"%s","fim":"%s"}""".formatted(dia, inicio, fim));
            intervalos.append("""
                    {"diaSemana":"%s","tipo":"ALMOCO","inicio":"12:00","fim":"13:00"},\
                    {"diaSemana":"%s","tipo":"DESCANSO","inicio":"15:00","fim":"15:30"}""".formatted(dia, dia));
        }
        return "{\"horarios\":[" + horarios + "],\"intervalos\":[" + intervalos + "]}";
    }

    protected ResultActions definirAgenda(MockMvc cliente, long medicoId, String json) throws Exception {
        return cliente.perform(put("/api/medicos/{id}/agenda-semanal", medicoId)
                .contentType(APPLICATION_JSON).content(json));
    }

    /** Médico novo já com a {@link #AGENDA_PADRAO}. */
    protected long criarMedicoComAgenda() throws Exception {
        long medico = criarMedico();
        definirAgenda(mockMvc, medico, AGENDA_PADRAO).andExpect(status().isOk());
        return medico;
    }

    protected ResultActions bloquear(long medicoId, OffsetDateTime inicio, OffsetDateTime fim) throws Exception {
        return postJson("/api/medicos/" + medicoId + "/bloqueios", """
                {"inicio":"%s","fim":"%s","motivo":"Congresso fictício"}""".formatted(inicio, fim));
    }

    protected ResultActions cadastrarFeriado(LocalDate data) throws Exception {
        return postJson("/api/feriados", """
                {"data":"%s","descricao":"Feriado fictício"}""".formatted(data));
    }

    protected ResultActions reagendar(long consultaId, OffsetDateTime novoInicio) throws Exception {
        return postJson("/api/consultas/" + consultaId + "/reagendamento",
                "{\"novoInicio\":\"" + novoInicio + "\"}");
    }
}
