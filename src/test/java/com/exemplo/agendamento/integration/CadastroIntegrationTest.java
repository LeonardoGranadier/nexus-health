package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.support.DadosFicticios;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CadastroIntegrationTest extends IntegracaoBase {

    @Test
    void cadastraEBuscaPaciente() throws Exception {
        String cpf = DadosFicticios.cpf();
        var resultado = postJson("/api/pacientes", """
                {"nome":"  Ana Fictícia  ","cpf":"%s","email":"ANA.FICTICIA@Exemplo.com","dataNascimento":"1985-03-10"}
                """.formatted(cpf))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.nome").value("Ana Fictícia"))
                .andExpect(jsonPath("$.email").value("a***@exemplo.com"));

        mockMvc.perform(get("/api/pacientes/{id}", idDe(resultado)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cpf").value(com.exemplo.agendamento.dto.Mascara.cpf(cpf)));
    }

    @Test
    void rejeitaPacienteComCpfDuplicado() throws Exception {
        String cpf = DadosFicticios.cpf();
        String json = """
                {"nome":"Fulano","cpf":"%s","email":"%s","dataNascimento":"1990-01-01"}""";
        postJson("/api/pacientes", json.formatted(cpf, DadosFicticios.email("a"))).andExpect(status().isCreated());

        postJson("/api/pacientes", json.formatted(cpf, DadosFicticios.email("b")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Já existe paciente cadastrado com esse CPF"));
    }

    @Test
    void rejeitaPacienteInvalidoComListaDeErros() throws Exception {
        postJson("/api/pacientes", """
                {"nome":"","cpf":"12345678900","email":"nao-e-email","dataNascimento":"2999-01-01"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Dados inválidos"))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("nome")))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("cpf")))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("email")))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("dataNascimento")));
    }

    @Test
    void cadastraMedicoERejeitaCrmDuplicado() throws Exception {
        String crm = DadosFicticios.crm();
        String json = """
                {"nome":"Dr. Fictício","crm":"%s","especialidade":"PEDIATRIA","email":"%s"}""";
        postJson("/api/medicos", json.formatted(crm, DadosFicticios.email("m1")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.especialidade").value("PEDIATRIA"));

        postJson("/api/medicos", json.formatted(crm, DadosFicticios.email("m2")))
                .andExpect(status().isConflict());
    }

    @Test
    void rejeitaEspecialidadeInexistenteEJsonMalformado() throws Exception {
        postJson("/api/medicos", """
                {"nome":"Dr. X","crm":"%s","especialidade":"ASTROLOGIA","email":"x@exemplo.com"}"""
                .formatted(DadosFicticios.crm()))
                .andExpect(status().isBadRequest());
        postJson("/api/medicos", "{ isso não é json").andExpect(status().isBadRequest());
    }

    @Test
    void listaMedicosPaginado() throws Exception {
        criarMedico();
        criarMedico();
        mockMvc.perform(get("/api/medicos").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tamanho").value(1))
                .andExpect(jsonPath("$.conteudo.length()").value(1))
                .andExpect(jsonPath("$.totalElementos").value(greaterThanOrEqualTo(2)));
    }

    @Test
    void retorna404ParaPacienteInexistente() throws Exception {
        mockMvc.perform(get("/api/pacientes/{id}", 999_999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void documentacaoOpenApiDisponivel() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/consultas']").exists());
    }
}
