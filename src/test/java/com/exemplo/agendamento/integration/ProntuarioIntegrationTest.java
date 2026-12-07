package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.support.Disparo;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.hasItem;

class ProntuarioIntegrationTest extends AtendimentoIntegracaoBase {
    private static final String EVOLUCAO = """
            {"queixaPrincipal":"Queixa fictícia","anamnese":"Anamnese fictícia","alergias":"Registro fictício",
             "sinaisVitais":{"pressaoSistolica":120,"pressaoDiastolica":80,"frequenciaCardiaca":75,
                            "temperatura":36.5,"peso":70.0,"altura":170.0},
             "hipoteseDiagnostica":"Hipótese fictícia","evolucao":"Evolução fictícia",
             "prescricao":"Registro fictício, sem emissão de receita"}
            """;

    private long atendimento(long paciente, long medico, int dia) throws Exception {
        long consulta = idDe(agendar(paciente, medico, daquiADias(dia, 9, 0)).andExpect(status().isCreated()));
        return idDe(checkin(consulta).andExpect(status().isCreated()));
    }

    private void iniciar(MockMvc cliente, long atendimento) throws Exception {
        acao(cliente, atendimento, "chamar").andExpect(status().isOk());
        acao(cliente, atendimento, "iniciar").andExpect(status().isOk());
    }

    private ResultActions registrar(MockMvc cliente, long atendimento, String corpo) throws Exception {
        return cliente.perform(post("/api/atendimentos/{id}/prontuario", atendimento)
                .contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    @Test
    void autorMedicoRegistroUnicoEAdendoDepoisDeFinalizar() throws Exception {
        long medico = criarMedico();
        long paciente = criarPaciente();
        long atendimento = atendimento(paciente, medico, 101);
        var credenciais = criarUsuario(Papel.MEDICO, null, medico);
        MockMvc profissional = comToken(login(credenciais.email(), credenciais.senha()).accessToken());
        registrar(profissional, atendimento, EVOLUCAO).andExpect(status().isUnprocessableContent());
        iniciar(profissional, atendimento);
        registrar(mockMvc, atendimento, EVOLUCAO).andExpect(status().isForbidden());
        var outro = autenticadoComo(Papel.MEDICO, null, criarMedico());
        registrar(outro, atendimento, EVOLUCAO).andExpect(status().isNotFound());
        long registro = idDe(registrar(profissional, atendimento, EVOLUCAO)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.autorId").value(credenciais.id()))
                .andExpect(jsonPath("$.pacienteId").value(paciente))
                .andExpect(jsonPath("$.tipo").value("EVOLUCAO"))
                .andExpect(jsonPath("$.sinaisVitais.peso").value(70.0)));
        registrar(profissional, atendimento, EVOLUCAO).andExpect(status().isConflict());
        acao(profissional, atendimento, "finalizar").andExpect(status().isOk());
        profissional.perform(post("/api/prontuarios/{id}/adendos", registro)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"texto\":\"Adendo fictício\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tipo").value("ADENDO"))
                .andExpect(jsonPath("$.registroOriginalId").value(registro));
        outro.perform(post("/api/prontuarios/{id}/adendos", registro)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"texto\":\"Texto fictício\"}"))
                .andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("select evolucao from registros_prontuario where id = ?",
                String.class, registro)).isEqualTo("Evolução fictícia");
        assertThatThrownBy(() -> jdbc.update("update registros_prontuario set evolucao = 'Outro' where id = ?", registro))
                .hasMessageContaining("somente inserção");
        assertThatThrownBy(() -> jdbc.update("delete from registros_prontuario where id = ?", registro))
                .hasMessageContaining("somente inserção");
        assertThatThrownBy(() -> jdbc.execute("truncate registros_prontuario"))
                .hasMessageContaining("somente inserção");
    }

    @Test
    void pacienteProprioAdminJustificadoRecepcaoNegadaEAuditoria() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        long atendimento = atendimento(paciente, medico, 102);
        MockMvc profissional = autenticadoComo(Papel.MEDICO, null, medico);
        iniciar(profissional, atendimento);
        registrar(profissional, atendimento, EVOLUCAO).andExpect(status().isCreated());
        MockMvc proprio = autenticadoComo(Papel.PACIENTE, paciente, null);
        proprio.perform(get("/api/pacientes/{id}/prontuario", paciente)).andExpect(status().isOk())
                .andExpect(jsonPath("$.conteudo[0].evolucao").value("Evolução fictícia"));
        long outroPaciente = criarPaciente();
        proprio.perform(get("/api/pacientes/{id}/prontuario", outroPaciente)).andExpect(status().isNotFound());
        MockMvc recepcao = autenticadoComo(Papel.RECEPCAO, null, null);
        recepcao.perform(get("/api/pacientes/{id}/prontuario", paciente)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/pacientes/{id}/prontuario", paciente)).andExpect(status().isForbidden());
        String url = "/api/pacientes/" + paciente + "/prontuario/acesso-administrativo";
        postJson(url, "{}").andExpect(status().isBadRequest());
        postJson(url, "{\"motivo\":\"CONFERENCIA_CADASTRAL\"}").andExpect(status().isUnprocessableContent());
        postJson(url, "{\"motivo\":\"AUDITORIA_CLINICA\"}").andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.conteudo[0].evolucao").value("Evolução fictícia"));
        recepcao.perform(post(url).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"AUDITORIA_CLINICA\"}")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/pacientes/{id}/auditoria", paciente))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conteudo[*].operacao", hasItem("LEITURA_PRONTUARIO_ADMIN")))
                .andExpect(jsonPath("$.conteudo[*].motivo", hasItem("AUDITORIA_CLINICA")))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("Evolução fictícia"))));
    }

    @Test
    void medicoEmAtendimentoLeHistoricoEForaDeleSomenteSeusRegistros() throws Exception {
        long paciente = criarPaciente();
        long medicoA = criarMedico();
        long medicoB = criarMedico();
        MockMvc a = autenticadoComo(Papel.MEDICO, null, medicoA);
        MockMvc b = autenticadoComo(Papel.MEDICO, null, medicoB);
        long atendimentoA = atendimento(paciente, medicoA, 103);
        iniciar(a, atendimentoA);
        registrar(a, atendimentoA, EVOLUCAO).andExpect(status().isCreated());
        acao(a, atendimentoA, "finalizar").andExpect(status().isOk());
        b.perform(get("/api/pacientes/{id}/prontuario", paciente)).andExpect(status().isNotFound());
        long atendimentoB = atendimento(paciente, medicoB, 104);
        iniciar(b, atendimentoB);
        b.perform(get("/api/pacientes/{id}/prontuario", paciente)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElementos").value(1));
        registrar(b, atendimentoB, EVOLUCAO).andExpect(status().isCreated());
        b.perform(get("/api/pacientes/{id}/prontuario", paciente)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElementos").value(2));
        acao(b, atendimentoB, "finalizar").andExpect(status().isOk());
        b.perform(get("/api/pacientes/{id}/prontuario", paciente)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElementos").value(1))
                .andExpect(jsonPath("$.conteudo[0].medicoId").value(medicoB));
    }

    @Test
    void validaCamposEConcorrenciaDaEvolucao() throws Exception {
        long paciente = criarPaciente();
        long medico = criarMedico();
        long atendimento = atendimento(paciente, medico, 105);
        MockMvc profissional = autenticadoComo(Papel.MEDICO, null, medico);
        iniciar(profissional, atendimento);
        registrar(profissional, atendimento, "{\"evolucao\":\"   \"}").andExpect(status().isBadRequest());
        registrar(profissional, atendimento,
                "{\"evolucao\":\"Texto fictício\",\"sinaisVitais\":{\"pressaoSistolica\":120}}")
                .andExpect(status().isBadRequest());
        var resultados = Disparo.disparar(6, i -> registrar(profissional, atendimento, EVOLUCAO));
        assertThat(resultados.stream().map(Disparo.Resposta::status).toList()).containsOnly(201, 409)
                .filteredOn(s -> s == 201).hasSize(1);
        assertThat(jdbc.queryForObject("select count(*) from registros_prontuario where atendimento_id = ?",
                Integer.class, atendimento)).isEqualTo(1);
    }

    @Test
    void swaggerDocumentaProntuario() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/atendimentos/{id}/prontuario'].post").exists())
                .andExpect(jsonPath("$.paths['/api/prontuarios/{id}/adendos'].post").exists())
                .andExpect(jsonPath("$.paths['/api/pacientes/{id}/prontuario'].get").exists())
                .andExpect(jsonPath("$.paths['/api/pacientes/{id}/prontuario/acesso-administrativo'].post").exists());
    }
}
