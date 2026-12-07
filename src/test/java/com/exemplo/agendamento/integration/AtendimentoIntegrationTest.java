package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.domain.Papel;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AtendimentoIntegrationTest extends AtendimentoIntegracaoBase {

    private static String dia(OffsetDateTime dataHora) {
        return dataHora.toLocalDate().format(DateTimeFormatter.ISO_LOCAL_DATE);
    }

    private org.springframework.test.web.servlet.ResultActions fila(MockMvc cliente, long medico, OffsetDateTime data,
                                                                    boolean incluirEncerrados) throws Exception {
        return cliente.perform(get("/api/medicos/{id}/fila", medico)
                .param("data", dia(data)).param("incluirEncerrados", String.valueOf(incluirEncerrados)));
    }

    @Test
    void fluxoCompletoDoCheckinAoFimDoAtendimento() throws Exception {
        long medico = criarMedico();
        OffsetDateTime inicio = daquiADias(60, 9, 0);
        long consulta = idDe(agendar(criarPaciente(), medico, inicio).andExpect(status().isCreated()));

        var criado = checkin(consulta)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.consultaId").value(consulta))
                .andExpect(jsonPath("$.medico.id").value(medico))
                .andExpect(jsonPath("$.status").value("AGUARDANDO"))
                .andExpect(jsonPath("$.checkinPor.papel").value("ADMIN"))
                .andExpect(jsonPath("$.chamadoEm").value(nullValue()));
        long atendimento = idDe(criado);
        criado.andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/api/atendimentos/" + atendimento));

        fila(mockMvc, medico, inicio, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aguardando").value(1))
                .andExpect(jsonPath("$.itens.length()").value(1))
                .andExpect(jsonPath("$.itens[0].posicao").value(1))
                .andExpect(jsonPath("$.itens[0].atendimento.id").value(atendimento));

        acao(atendimento, "chamar").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CHAMADO"))
                .andExpect(jsonPath("$.chamadoEm").exists());
        acao(atendimento, "iniciar").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EM_ATENDIMENTO"));
        acao(atendimento, "finalizar").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FINALIZADO"))
                .andExpect(jsonPath("$.encerradoEm").exists())
                .andExpect(jsonPath("$.tempoEsperaMinutos").value(0))
                .andExpect(jsonPath("$.duracaoMinutos").value(0));

        fila(mockMvc, medico, inicio, false).andExpect(jsonPath("$.itens.length()").value(0));
        fila(mockMvc, medico, inicio, true)
                .andExpect(jsonPath("$.itens.length()").value(1))
                .andExpect(jsonPath("$.itens[0].posicao").value(nullValue()))
                .andExpect(jsonPath("$.itens[0].atendimento.status").value("FINALIZADO"));
        mockMvc.perform(get("/api/atendimentos/{id}/historico", atendimento))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].statusAnterior").value("AGENDADO"))
                .andExpect(jsonPath("$[0].statusNovo").value("AGUARDANDO"))
                .andExpect(jsonPath("$[1].statusNovo").value("CHAMADO"))
                .andExpect(jsonPath("$[2].statusNovo").value("EM_ATENDIMENTO"))
                .andExpect(jsonPath("$[3].statusAnterior").value("EM_ATENDIMENTO"))
                .andExpect(jsonPath("$[3].statusNovo").value("FINALIZADO"));
        // a consulta em si não muda
        mockMvc.perform(get("/api/consultas/{id}", consulta)).andExpect(jsonPath("$.status").value("AGENDADA"));
    }

    @Test
    void filaOrdenadaPeloHorarioDaConsultaENaoPelaOrdemDeChegada() throws Exception {
        long medico = criarMedico();
        OffsetDateTime primeira = daquiADias(61, 9, 0);
        long c900 = idDe(agendar(criarPaciente(), medico, primeira));
        long c930 = idDe(agendar(criarPaciente(), medico, primeira.plusMinutes(30)));
        long c1000 = idDe(agendar(criarPaciente(), medico, primeira.plusMinutes(60)));
        // consulta de outro dia do mesmo médico não entra na fila deste dia
        long outroDia = idDe(agendar(criarPaciente(), medico, daquiADias(62, 9, 0)));

        long a1000 = idDe(checkin(c1000).andExpect(status().isCreated()));
        long a900 = idDe(checkin(c900).andExpect(status().isCreated()));
        long a930 = idDe(checkin(c930).andExpect(status().isCreated()));
        checkin(outroDia).andExpect(status().isCreated());

        fila(mockMvc, medico, primeira, false)
                .andExpect(jsonPath("$.data").value(dia(primeira)))
                .andExpect(jsonPath("$.aguardando").value(3))
                .andExpect(jsonPath("$.itens[*].atendimento.id").value(
                        org.hamcrest.Matchers.contains((int) a900, (int) a930, (int) a1000)))
                .andExpect(jsonPath("$.itens[*].posicao").value(org.hamcrest.Matchers.contains(1, 2, 3)));

        acao(a900, "chamar").andExpect(status().isOk());
        fila(mockMvc, medico, primeira, false)
                .andExpect(jsonPath("$.aguardando").value(2))
                .andExpect(jsonPath("$.itens[0].posicao").value(nullValue()))
                .andExpect(jsonPath("$.itens[0].atendimento.status").value("CHAMADO"))
                .andExpect(jsonPath("$.itens[1].posicao").value(1))
                .andExpect(jsonPath("$.itens[2].posicao").value(2));
    }

    @Test
    void checkinSoUmaVezSoDeConsultaAgendadaESoNaJanela() throws Exception {
        long medico = criarMedico();
        long consulta = idDe(agendar(criarPaciente(), medico, daquiADias(63, 9, 0)));

        // fora da janela: a consulta está a dias de distância
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/consultas/{id}/check-in", consulta))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail")
                        .value("Check-in permitido somente a partir de 1 hora antes do início da consulta"));

        checkin(consulta).andExpect(status().isCreated());
        checkin(consulta)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Check-in já realizado para essa consulta"));

        long cancelada = idDe(agendar(criarPaciente(), medico, daquiADias(63, 10, 0)));
        postJson("/api/consultas/" + cancelada + "/cancelamento", "{\"motivo\":\"Desistência\"}")
                .andExpect(status().isOk());
        checkin(cancelada)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Não é permitido fazer check-in de consulta cancelada"));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/consultas/{id}/check-in", 999_999_999L))
                .andExpect(status().isNotFound());
    }

    @Test
    void umPacienteEmAtendimentoPorMedico() throws Exception {
        long medico = criarMedico();
        OffsetDateTime inicio = daquiADias(64, 9, 0);
        long a = idDe(checkin(idDe(agendar(criarPaciente(), medico, inicio))));
        long b = idDe(checkin(idDe(agendar(criarPaciente(), medico, inicio.plusMinutes(30)))));
        acao(a, "chamar").andExpect(status().isOk());
        acao(b, "chamar").andExpect(status().isConflict());

        acao(a, "iniciar").andExpect(status().isOk());
        acao(b, "chamar")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("O médico já está com um paciente chamado ou em atendimento"));

        acao(a, "finalizar").andExpect(status().isOk());
        acao(b, "chamar").andExpect(status().isOk());
        acao(b, "iniciar").andExpect(status().isOk());

        // outro médico atende em paralelo sem conflito
        long outro = idDe(checkin(idDe(agendar(criarPaciente(), criarMedico(), inicio))));
        acao(outro, "chamar").andExpect(status().isOk());
        acao(outro, "iniciar").andExpect(status().isOk());
    }

    @Test
    void transicoesInvalidasNaoComparecimentoECancelamento() throws Exception {
        long medico = criarMedico();
        OffsetDateTime inicio = daquiADias(65, 9, 0);
        long faltou = idDe(checkin(idDe(agendar(criarPaciente(), medico, inicio))));
        long desistiu = idDe(checkin(idDe(agendar(criarPaciente(), medico, inicio.plusMinutes(30)))));

        acao(faltou, "finalizar")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Atendimento com status AGUARDANDO não pode passar para FINALIZADO"));
        acao(faltou, "nao-compareceu").andExpect(status().isUnprocessableContent());
        acao(faltou, "chamar").andExpect(status().isOk());
        acao(faltou, "nao-compareceu").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NAO_COMPARECEU"));
        acao(faltou, "chamar").andExpect(status().isUnprocessableContent());

        postJson("/api/atendimentos/" + desistiu + "/cancelar", "{}").andExpect(status().isBadRequest());
        postJson("/api/atendimentos/" + desistiu + "/cancelar", "{\"motivo\":\"  Paciente desistiu  \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADO"))
                .andExpect(jsonPath("$.motivoCancelamento").value("Paciente desistiu"));
        postJson("/api/atendimentos/" + desistiu + "/cancelar", "{\"motivo\":\"De novo\"}")
                .andExpect(status().isUnprocessableContent());
        mockMvc.perform(get("/api/atendimentos/{id}/historico", desistiu))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].motivo").value("Paciente desistiu"));

        fila(mockMvc, medico, inicio, false).andExpect(jsonPath("$.itens.length()").value(0));
        fila(mockMvc, medico, inicio, true).andExpect(jsonPath("$.itens.length()").value(2));
        acao(999_999_999L, "chamar").andExpect(status().isNotFound());
    }

    @Test
    void medicoConduzSoAPropriaFilaERecepcaoFazCheckin() throws Exception {
        long medico = criarMedico();
        OffsetDateTime inicio = daquiADias(66, 9, 0);
        long consulta = idDe(agendar(criarPaciente(), medico, inicio));
        MockMvc recepcao = autenticadoComo(Papel.RECEPCAO, null, null);
        MockMvc medicoDaFila = autenticadoComo(Papel.MEDICO, null, medico);
        MockMvc outroMedico = autenticadoComo(Papel.MEDICO, null, criarMedico());

        checkin(medicoDaFila, consulta).andExpect(status().isForbidden());
        long atendimento = idDe(checkin(recepcao, consulta)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.checkinPor.papel").value("RECEPCAO")));

        fila(outroMedico, medico, inicio, false).andExpect(status().isForbidden());
        outroMedico.perform(get("/api/atendimentos/{id}", atendimento)).andExpect(status().isNotFound());
        acao(outroMedico, atendimento, "chamar").andExpect(status().isNotFound());

        fila(medicoDaFila, medico, inicio, false).andExpect(status().isOk())
                .andExpect(jsonPath("$.itens.length()").value(1));
        acao(medicoDaFila, atendimento, "chamar").andExpect(status().isOk());
        medicoDaFila.perform(get("/api/atendimentos/{id}/historico", atendimento))
                .andExpect(jsonPath("$[1].alteradoPor.papel").value("MEDICO"));
    }

    @Test
    void bancoGaranteUmAtendimentoPorConsultaEHistoricoImutavel() throws Exception {
        long medico = criarMedico();
        long consulta = idDe(agendar(criarPaciente(), medico, daquiADias(67, 9, 0)));
        long atendimento = idDe(checkin(consulta));

        assertThatThrownBy(() -> jdbc.update("""
                insert into atendimentos (consulta_id, medico_id, status, checkin_em, checkin_por_id, checkin_por_papel)
                select consulta_id, medico_id, 'AGUARDANDO', now(), checkin_por_id, checkin_por_papel
                from atendimentos where id = ?""", atendimento))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("uk_atendimentos_consulta");
        // o médico do atendimento precisa ser o da consulta
        assertThatThrownBy(() -> jdbc.update("update atendimentos set medico_id = ? where id = ?",
                criarMedico(), atendimento))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("fk_atendimentos_consulta_medico");
        assertThatThrownBy(() -> jdbc.update(
                "update atendimentos_historico_status set motivo = 'x' where atendimento_id = ?", atendimento))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("não pode ser alterado");
        assertThatThrownBy(() -> jdbc.update(
                "delete from atendimentos_historico_status where atendimento_id = ?", atendimento))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("não pode ser alterado");
        assertThatThrownBy(() -> jdbc.execute("truncate atendimentos_historico_status"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("não pode ser alterado");
        Integer historicos = jdbc.queryForObject(
                "select count(*) from atendimentos_historico_status where atendimento_id = ?", Integer.class,
                atendimento);
        assertThat(historicos).isEqualTo(1);
    }

    @Test
    void filaComAgendadosMostraConsultasDoDiaAindaSemCheckin() throws Exception {
        long medico = criarMedico();
        OffsetDateTime primeira = daquiADias(68, 9, 0);
        long c900 = idDe(agendar(criarPaciente(), medico, primeira));
        long c930 = idDe(agendar(criarPaciente(), medico, primeira.plusMinutes(30)));
        long cancelada = idDe(agendar(criarPaciente(), medico, primeira.plusMinutes(60)));
        postJson("/api/consultas/" + cancelada + "/cancelamento", "{\"motivo\":\"Desistência\"}")
                .andExpect(status().isOk());
        long a930 = idDe(checkin(c930).andExpect(status().isCreated()));

        mockMvc.perform(get("/api/medicos/{id}/fila", medico)
                        .param("data", dia(primeira)).param("incluirAgendados", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agendados").value(1))
                .andExpect(jsonPath("$.aguardando").value(1))
                .andExpect(jsonPath("$.itens.length()").value(2))
                .andExpect(jsonPath("$.itens[0].atendimento.status").value("AGENDADO"))
                .andExpect(jsonPath("$.itens[0].atendimento.id").value(nullValue()))
                .andExpect(jsonPath("$.itens[0].atendimento.consultaId").value(c900))
                .andExpect(jsonPath("$.itens[0].posicao").value(nullValue()))
                .andExpect(jsonPath("$.itens[1].atendimento.id").value(a930))
                .andExpect(jsonPath("$.itens[1].posicao").value(1))
                .andExpect(jsonPath("$.itens[1].atendimento.tempoEsperaMinutos").isNumber());

        // sem o filtro, a fila continua só com quem fez check-in
        fila(mockMvc, medico, primeira, false)
                .andExpect(jsonPath("$.agendados").value(0))
                .andExpect(jsonPath("$.itens.length()").value(1));
    }

    @Test
    void chamarProximoSegueAOrdemDaFilaEAvisaQuandoEstaVazia() throws Exception {
        long medico = criarMedico();
        OffsetDateTime primeira = daquiADias(69, 9, 0);
        long c900 = idDe(agendar(criarPaciente(), medico, primeira));
        long c930 = idDe(agendar(criarPaciente(), medico, primeira.plusMinutes(30)));
        long a930 = idDe(checkin(c930).andExpect(status().isCreated()));
        long a900 = idDe(checkin(c900).andExpect(status().isCreated()));
        MockMvc medicoDaFila = autenticadoComo(Papel.MEDICO, null, medico);

        medicoDaFila.perform(post("/api/medicos/{id}/fila/chamar-proximo", medico).param("data", dia(primeira)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(a900))
                .andExpect(jsonPath("$.status").value("CHAMADO"));
        medicoDaFila.perform(post("/api/medicos/{id}/fila/chamar-proximo", medico).param("data", dia(primeira)))
                .andExpect(status().isConflict());
        acao(a900, "nao-compareceu").andExpect(status().isOk());
        medicoDaFila.perform(post("/api/medicos/{id}/fila/chamar-proximo", medico).param("data", dia(primeira)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(a930));
        acao(a930, "nao-compareceu").andExpect(status().isOk());
        medicoDaFila.perform(post("/api/medicos/{id}/fila/chamar-proximo", medico).param("data", dia(primeira)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Nenhum paciente aguardando na fila do médico nesse dia"));

        MockMvc outroMedico = autenticadoComo(Papel.MEDICO, null, criarMedico());
        outroMedico.perform(post("/api/medicos/{id}/fila/chamar-proximo", medico).param("data", dia(primeira)))
                .andExpect(status().isForbidden());
        medicoDaFila.perform(get("/api/atendimentos/{id}/historico", a900))
                .andExpect(jsonPath("$[1].statusNovo").value("CHAMADO"))
                .andExpect(jsonPath("$[1].alteradoPor.papel").value("MEDICO"));
    }

    @Test
    void atendimentoDeDiaAnteriorVisivelERecuperavel() throws Exception {
        long medico = criarMedico();
        OffsetDateTime anterior = daquiADias(80, 9, 0);
        long atendimento = idDe(checkin(idDe(agendar(criarPaciente(), medico, anterior))));
        acao(atendimento, "chamar").andExpect(status().isOk());
        acao(atendimento, "iniciar").andExpect(status().isOk());
        OffsetDateTime seguinte = anterior.plusDays(1);
        long novo = idDe(checkin(idDe(agendar(criarPaciente(), medico, seguinte))));
        fila(mockMvc, medico, seguinte, false)
                .andExpect(jsonPath("$.pendentesAnteriores[0].id").value(atendimento))
                .andExpect(jsonPath("$.pendentesAnteriores[0].status").value("EM_ATENDIMENTO"));
        acao(novo, "chamar").andExpect(status().isConflict());
        acao(atendimento, "finalizar").andExpect(status().isOk());
        acao(novo, "chamar").andExpect(status().isOk());
        fila(mockMvc, medico, seguinte, false).andExpect(jsonPath("$.pendentesAnteriores.length()").value(0));
    }
}
