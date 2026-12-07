package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.support.DadosFicticios;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Autorização por papel e por dono, com tokens reais. Cenário fictício por teste: dois pacientes e dois médicos,
 * cada um com o próprio usuário, uma recepção e uma consulta para cada par (paciente A/médico A, paciente B/médico B).
 */
class AutorizacaoIntegrationTest extends IntegracaoBase {

    private long pacienteA;
    private long pacienteB;
    private long medicoA;
    private long medicoB;
    private long consultaA;
    private long consultaB;

    private Credenciais usuarioPacienteA;
    private Credenciais usuarioRecepcao;

    private MockMvc comoPacienteA;
    private MockMvc comoPacienteB;
    private MockMvc comoMedicoA;
    private MockMvc comoRecepcao;

    @BeforeEach
    void montarCenario() throws Exception {
        pacienteA = criarPaciente();
        pacienteB = criarPaciente();
        medicoA = criarMedico();
        medicoB = criarMedico();
        consultaA = idDe(agendar(pacienteA, medicoA, daquiADias(6, 9, 0)).andExpect(status().isCreated()));
        consultaB = idDe(agendar(pacienteB, medicoB, daquiADias(6, 10, 0)).andExpect(status().isCreated()));

        usuarioPacienteA = criarUsuario(Papel.PACIENTE, pacienteA, null);
        usuarioRecepcao = criarUsuario(Papel.RECEPCAO, null, null);
        comoPacienteA = cliente(usuarioPacienteA);
        comoPacienteB = autenticadoComo(Papel.PACIENTE, pacienteB, null);
        comoMedicoA = autenticadoComo(Papel.MEDICO, null, medicoA);
        // o médico B tem usuário, mas não é usado diretamente: a agenda dele não pode vazar para o médico A
        criarUsuario(Papel.MEDICO, null, medicoB);
        comoRecepcao = cliente(usuarioRecepcao);
    }

    // ---- paciente ----

    @Test
    void pacienteVeSoAsPropriasConsultas() throws Exception {
        comoPacienteA.perform(get("/api/consultas/{id}", consultaA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paciente.id").value(pacienteA));
        comoPacienteA.perform(get("/api/consultas/{id}", consultaB))
                .andExpect(status().isNotFound());
        comoPacienteA.perform(get("/api/consultas/{id}/historico-horarios", consultaB))
                .andExpect(status().isNotFound());

        comoPacienteA.perform(get("/api/consultas").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conteudo[*].id", hasItem((int) consultaA)))
                .andExpect(jsonPath("$.conteudo[*].id", not(hasItem((int) consultaB))))
                .andExpect(jsonPath("$.conteudo[*].paciente.id", everyItem(is((int) pacienteA))));

        comoPacienteA.perform(get("/api/consultas").param("pacienteId", String.valueOf(pacienteB)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        comoPacienteA.perform(get("/api/consultas").param("pacienteId", String.valueOf(pacienteA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElementos").value(1));
    }

    @Test
    void pacienteAgendaSoParaSiMesmo() throws Exception {
        agendarComo(comoPacienteA, pacienteA, medicoB, daquiADias(7, 14, 0))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paciente.id").value(pacienteA));

        agendarComo(comoPacienteA, pacienteB, medicoA, daquiADias(7, 15, 0))
                .andExpect(status().isForbidden());
    }

    @Test
    void pacienteNaoCancelaNemReagendaConsultaAlheia() throws Exception {
        cancelarComo(comoPacienteA, consultaB).andExpect(status().isNotFound());
        reagendarComo(comoPacienteA, consultaB, daquiADias(8, 9, 0)).andExpect(status().isNotFound());
        comoPacienteB.perform(get("/api/consultas/{id}", consultaB))
                .andExpect(jsonPath("$.status").value("AGENDADA"))
                .andExpect(jsonPath("$.inicio").value(iso(daquiADias(6, 10, 0))));
    }

    @Test
    void pacienteAcessaSoOProprioCadastroENaoListaPacientes() throws Exception {
        comoPacienteA.perform(get("/api/pacientes")).andExpect(status().isForbidden());
        comoPacienteA.perform(get("/api/pacientes/{id}", pacienteA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(pacienteA));
        comoPacienteA.perform(get("/api/pacientes/{id}", pacienteB)).andExpect(status().isNotFound());
        comoPacienteA.perform(get("/api/pacientes/{id}/aceites", pacienteA)).andExpect(status().isOk());
        comoPacienteA.perform(get("/api/pacientes/{id}/aceites", pacienteB)).andExpect(status().isNotFound());
        comoPacienteA.perform(get("/api/usuarios")).andExpect(status().isForbidden());
    }

    // ---- médico ----

    @Test
    void medicoListaSoAPropriaAgenda() throws Exception {
        comoMedicoA.perform(get("/api/consultas").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conteudo[*].id", hasItem((int) consultaA)))
                .andExpect(jsonPath("$.conteudo[*].medico.id", everyItem(is((int) medicoA))));
        comoMedicoA.perform(get("/api/consultas").param("medicoId", String.valueOf(medicoB)))
                .andExpect(status().isForbidden());

        comoMedicoA.perform(get("/api/consultas/{id}", consultaA)).andExpect(status().isOk());
        comoMedicoA.perform(get("/api/consultas/{id}", consultaB)).andExpect(status().isNotFound());
    }

    @Test
    void medicoNaoAgendaCancelaNemReagenda() throws Exception {
        agendarComo(comoMedicoA, pacienteA, medicoA, daquiADias(7, 16, 0)).andExpect(status().isForbidden());
        cancelarComo(comoMedicoA, consultaA).andExpect(status().isForbidden());
        reagendarComo(comoMedicoA, consultaA, daquiADias(8, 10, 0)).andExpect(status().isForbidden());
        comoMedicoA.perform(get("/api/pacientes/{id}", pacienteA)).andExpect(status().isForbidden());
        comoMedicoA.perform(get("/api/pacientes")).andExpect(status().isForbidden());

        mockMvc.perform(get("/api/consultas/{id}", consultaA))
                .andExpect(jsonPath("$.status").value("AGENDADA"))
                .andExpect(jsonPath("$.inicio").value(iso(daquiADias(6, 9, 0))));
    }

    // ---- recepção ----

    @Test
    void recepcaoAgendaCancelaEReagendaParaQualquerPaciente() throws Exception {
        long nova = idDe(agendarComo(comoRecepcao, pacienteB, medicoA, daquiADias(9, 9, 0))
                .andExpect(status().isCreated()));
        reagendarComo(comoRecepcao, consultaA, daquiADias(9, 11, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inicio").value(iso(daquiADias(9, 11, 0))));
        cancelarComo(comoRecepcao, consultaB)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADA"))
                .andExpect(jsonPath("$.canceladaPor.usuarioId").value(usuarioRecepcao.id()))
                .andExpect(jsonPath("$.canceladaPor.papel").value("RECEPCAO"));
        comoRecepcao.perform(get("/api/consultas/{id}", nova)).andExpect(status().isOk());
    }

    @Test
    void recepcaoNaoAdministraUsuariosNemDocumentos() throws Exception {
        comoRecepcao.perform(get("/api/usuarios")).andExpect(status().isForbidden());
        comoRecepcao.perform(post("/api/usuarios").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email":"%s","senha":"Senha-ficticia-1","papel":"ADMIN"}"""
                        .formatted(DadosFicticios.email("intruso"))))
                .andExpect(status().isForbidden());
        comoRecepcao.perform(post("/api/documentos-legais").contentType(MediaType.APPLICATION_JSON).content("""
                        {"tipo":"TERMOS_DE_USO","versao":"r-%d","titulo":"x","conteudo":"Texto fictício."}"""
                        .formatted(DadosFicticios.proximo())))
                .andExpect(status().isForbidden());
        comoRecepcao.perform(post("/api/medicos").contentType(MediaType.APPLICATION_JSON).content("""
                        {"nome":"Dr. X","crm":"%s","especialidade":"PEDIATRIA","email":"%s"}"""
                        .formatted(DadosFicticios.crm(), DadosFicticios.email("m"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void listagemEDetalheMascaradosEAcessoCompletoJustificado() throws Exception {
        String cpf = DadosFicticios.cpf();
        String email = "maria." + DadosFicticios.proximo() + "@exemplo.com";
        long id = idDe(comoRecepcao.perform(post("/api/pacientes").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"nome":"Maria Fictícia","cpf":"%s","email":"%s","telefone":"11987654321",
                         "dataNascimento":"1990-01-01"}""".formatted(cpf, email)))
                .andExpect(status().isCreated()));

        String lista = comoRecepcao.perform(get("/api/pacientes").param("size", "100").param("sort", "id,desc"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> cpfs = JsonPath.read(lista, "$.conteudo[?(@.id == " + id + ")].cpf");
        List<String> emails = JsonPath.read(lista, "$.conteudo[?(@.id == " + id + ")].email");
        List<String> telefones = JsonPath.read(lista, "$.conteudo[?(@.id == " + id + ")].telefone");
        assertThat(cpfs).containsExactly("***." + cpf.substring(3, 6) + "." + cpf.substring(6, 9) + "-**");
        assertThat(emails).containsExactly("m***@exemplo.com");
        assertThat(telefones).containsExactly("*******4321");
        assertThat(lista).doesNotContain(cpf).doesNotContain(email);

        comoRecepcao.perform(get("/api/pacientes/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cpf").value(com.exemplo.agendamento.dto.Mascara.cpf(cpf)))
                .andExpect(jsonPath("$.email").value("m***@exemplo.com"))
                .andExpect(jsonPath("$.telefone").value("*******4321"));
        comoRecepcao.perform(post("/api/pacientes/{id}/dados-completos", id)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motivo\":\"CONFERENCIA_CADASTRAL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cpf").value(cpf))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.telefone").value("11987654321"));
    }

    // ---- responsável gravado ----

    @Test
    void cancelamentoPeloPacienteGravaOResponsavel() throws Exception {
        cancelarComo(comoPacienteA, consultaA)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADA"))
                .andExpect(jsonPath("$.canceladaPor.usuarioId").value(usuarioPacienteA.id()))
                .andExpect(jsonPath("$.canceladaPor.papel").value("PACIENTE"));

        mockMvc.perform(get("/api/consultas/{id}", consultaA))
                .andExpect(jsonPath("$.canceladaPor.usuarioId").value(usuarioPacienteA.id()))
                .andExpect(jsonPath("$.canceladaPor.papel").value("PACIENTE"));
    }

    @Test
    void reagendamentoPelaRecepcaoGravaOResponsavelNoHistorico() throws Exception {
        reagendarComo(comoRecepcao, consultaA, daquiADias(10, 15, 30)).andExpect(status().isOk());

        comoPacienteA.perform(get("/api/consultas/{id}/historico-horarios", consultaA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].inicioAnterior").value(iso(daquiADias(6, 9, 0))))
                .andExpect(jsonPath("$[0].reagendadaPor.usuarioId").value(usuarioRecepcao.id()))
                .andExpect(jsonPath("$[0].reagendadaPor.papel").value("RECEPCAO"));
        comoMedicoA.perform(get("/api/consultas/{id}/historico-horarios", consultaA)).andExpect(status().isOk());
    }

    @Test
    void reagendamentoPeloPacienteGravaOPapelPaciente() throws Exception {
        reagendarComo(comoPacienteA, consultaA, daquiADias(10, 16, 0)).andExpect(status().isOk());
        mockMvc.perform(get("/api/consultas/{id}/historico-horarios", consultaA))
                .andExpect(jsonPath("$[0].reagendadaPor.usuarioId").value(usuarioPacienteA.id()))
                .andExpect(jsonPath("$[0].reagendadaPor.papel").value("PACIENTE"));
    }

    // ---- gestão de usuários (ADMIN) ----

    @Test
    void adminValidaVinculoEEmailDuplicadoAoCriarUsuario() throws Exception {
        criarUsuarioHttp("""
                {"email":"%s","senha":"Senha-ficticia-1","papel":"MEDICO"}"""
                .formatted(DadosFicticios.email("medico")))
                .andExpect(status().isUnprocessableContent());
        criarUsuarioHttp("""
                {"email":"%s","senha":"Senha-ficticia-1","papel":"RECEPCAO","pacienteId":%d}"""
                .formatted(DadosFicticios.email("recepcao"), pacienteA))
                .andExpect(status().isUnprocessableContent());

        criarUsuarioHttp("""
                {"email":"%s","senha":"Senha-ficticia-1","papel":"RECEPCAO"}""".formatted(usuarioRecepcao.email()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Já existe usuário cadastrado com esse e-mail"));
        criarUsuarioHttp("""
                {"email":"%s","senha":"Senha-ficticia-1","papel":"PACIENTE","pacienteId":%d}"""
                .formatted(DadosFicticios.email("paciente"), pacienteA))
                .andExpect(status().isConflict());
    }

    @Test
    void adminCriaUsuarioEListaComEmailMascarado() throws Exception {
        String email = "joana." + DadosFicticios.proximo() + "@exemplo.com";
        long id = idDe(criarUsuarioHttp("""
                {"email":"%s","senha":"Senha-ficticia-1","papel":"RECEPCAO"}""".formatted(email))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.senha").doesNotExist()));

        String lista = mockMvc.perform(get("/api/usuarios").param("size", "100").param("sort", "id,desc"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> emails = JsonPath.read(lista, "$.conteudo[?(@.id == " + id + ")].email");
        assertThat(emails).containsExactly("j***@exemplo.com");
        mockMvc.perform(get("/api/usuarios/{id}", id)).andExpect(jsonPath("$.email").value(email));
    }

    // ---- utilitários ----

    private static String iso(OffsetDateTime horario) {
        return horario.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private MockMvc cliente(Credenciais credenciais) {
        return comToken(login(credenciais.email(), credenciais.senha()).accessToken());
    }

    private ResultActions criarUsuarioHttp(String json) throws Exception {
        return mockMvc.perform(post("/api/usuarios").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static ResultActions agendarComo(MockMvc cliente, long pacienteId, long medicoId, OffsetDateTime inicio)
            throws Exception {
        return cliente.perform(post("/api/consultas").contentType(MediaType.APPLICATION_JSON).content("""
                {"pacienteId":%d,"medicoId":%d,"inicio":"%s"}""".formatted(pacienteId, medicoId, inicio)));
    }

    private static ResultActions cancelarComo(MockMvc cliente, long consultaId) throws Exception {
        return cliente.perform(post("/api/consultas/{id}/cancelamento", consultaId)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"motivo":"Motivo fictício"}"""));
    }

    private static ResultActions reagendarComo(MockMvc cliente, long consultaId, OffsetDateTime novoInicio)
            throws Exception {
        return cliente.perform(post("/api/consultas/{id}/reagendamento", consultaId)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"novoInicio":"%s","motivo":"Motivo fictício"}""".formatted(novoInicio)));
    }
}
