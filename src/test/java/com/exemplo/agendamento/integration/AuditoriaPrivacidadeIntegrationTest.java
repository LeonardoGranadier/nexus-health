package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.support.DadosFicticios;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuditoriaPrivacidadeIntegrationTest extends IntegracaoBase {
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void acessoCompletoExigeMotivoERegistraAutorSemDadosSensíveis() throws Exception {
        long paciente = criarPacienteSemAceites();
        var recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        var cliente = comToken(login(recepcao.email(), recepcao.senha()).accessToken());
        cliente.perform(get("/api/pacientes/{id}", paciente))
                .andExpect(status().isOk()).andExpect(jsonPath("$.telefone").value("*******4321"));
        cliente.perform(post("/api/pacientes/{id}/dados-completos", paciente)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        cliente.perform(post("/api/pacientes/{id}/dados-completos", paciente)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motivo\":\"ATENDIMENTO\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.telefone").value("11987654321"));
        assertThat(jdbc.queryForObject("""
                select count(*) from auditoria_pacientes where paciente_id = ? and usuario_id = ?
                and operacao = 'LEITURA_COMPLETA' and motivo = 'ATENDIMENTO'""",
                Integer.class, paciente, recepcao.id())).isEqualTo(1);
        cliente.perform(get("/api/pacientes/{id}/auditoria", paciente)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/pacientes/{id}/auditoria", paciente))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conteudo[*].operacao", hasItem("LEITURA_COMPLETA")))
                .andExpect(jsonPath("$.conteudo[*].motivo", hasItem("ATENDIMENTO")));
    }

    @Test
    void pacienteVeProprioCadastroENaoPodeSolicitarDadosDeTerceiros() throws Exception {
        long paciente = criarPacienteSemAceites();
        long outro = criarPacienteSemAceites();
        var cliente = autenticadoComo(Papel.PACIENTE, paciente, null);
        cliente.perform(get("/api/pacientes/{id}", paciente))
                .andExpect(status().isOk()).andExpect(jsonPath("$.telefone").value("11987654321"));
        cliente.perform(get("/api/pacientes/{id}", outro)).andExpect(status().isNotFound());
        cliente.perform(post("/api/pacientes/{id}/dados-completos", outro)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motivo\":\"ATENDIMENTO\"}"))
                .andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("""
                select count(*) from auditoria_pacientes where paciente_id = ?
                and papel = 'PACIENTE' and operacao = 'LEITURA_COMPLETA'""",
                Integer.class, paciente)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                select count(*) from auditoria_pacientes where paciente_id = ? and papel = 'PACIENTE'""",
                Integer.class, outro)).isZero();
    }

    @Test
    void aceiteProprioEAssistidoPreservamAutorOriginalNaRepeticao() throws Exception {
        long paciente = criarPacienteSemAceites();
        long outro = criarPacienteSemAceites();
        long documento = cadastrarDocumento("TERMOS_DE_USO");
        ativar(documento).andExpect(status().isOk());
        var credenciais = criarUsuario(Papel.PACIENTE, paciente, null);
        var cliente = comToken(login(credenciais.email(), credenciais.senha()).accessToken());
        String body = "{\"documentoId\":" + documento + "}";
        cliente.perform(post("/api/pacientes/{id}/aceites", paciente)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.modalidade").value("PROPRIO"))
                .andExpect(jsonPath("$.registradoPor.usuarioId").value(credenciais.id()));
        mockMvc.perform(post("/api/pacientes/{id}/aceites", paciente)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.modalidade").value("PROPRIO"))
                .andExpect(jsonPath("$.registradoPor.usuarioId").value(credenciais.id()));
        mockMvc.perform(post("/api/pacientes/{id}/aceites", outro)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.modalidade").value("ASSISTIDO"))
                .andExpect(jsonPath("$.registradoPor.papel").value("ADMIN"));
    }

    @Test
    void atualizacaoRegistraNomesDosCamposSemValoresEHistoricoImutavel() throws Exception {
        long paciente = criarPacienteSemAceites();
        String email = DadosFicticios.email("novo");
        String json = """
                {"nome":"Novo Nome Fictício","email":"%s","telefone":"11987654321","dataNascimento":"1990-01-01"}
                """.formatted(email);
        mockMvc.perform(put("/api/pacientes/{id}", paciente).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isOk()).andExpect(jsonPath("$.nome").value("Novo Nome Fictício"));
        mockMvc.perform(put("/api/pacientes/{id}", paciente).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isOk());
        String campos = jdbc.queryForObject("""
                select campos_alterados from auditoria_pacientes
                where paciente_id = ? and operacao = 'ATUALIZACAO_CADASTRAL'""", String.class, paciente);
        assertThat(campos).isEqualTo("NOME,EMAIL").doesNotContain(email);
        mockMvc.perform(get("/api/pacientes/{id}/auditoria", paciente))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conteudo[1].operacao").value("ATUALIZACAO_CADASTRAL"))
                .andExpect(jsonPath("$.conteudo[1].camposAlterados", hasItem("NOME")));
        Long evento = jdbc.queryForObject("""
                select id from auditoria_pacientes where paciente_id = ?
                and operacao = 'ATUALIZACAO_CADASTRAL'""", Long.class, paciente);
        assertThatThrownBy(() -> jdbc.update("update auditoria_pacientes set motivo = null where id = ?", evento))
                .hasMessageContaining("somente inserção");
        assertThatThrownBy(() -> jdbc.update("delete from auditoria_pacientes where id = ?", evento))
                .hasMessageContaining("somente inserção");
        assertThatThrownBy(() -> jdbc.execute("truncate auditoria_pacientes"))
                .hasMessageContaining("somente inserção");
    }
}
