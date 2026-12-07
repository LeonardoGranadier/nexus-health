package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.dto.LoginRequest;
import com.exemplo.agendamento.dto.TokensResponse;
import com.exemplo.agendamento.dto.UsuarioRequest;
import com.exemplo.agendamento.service.AutenticacaoService;
import com.exemplo.agendamento.service.UsuarioService;
import com.exemplo.agendamento.support.DadosFicticios;
import com.exemplo.agendamento.support.PostgresEmbarcado;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base dos testes de integração: aplicação completa, PostgreSQL embarcado e segurança real (JWT emitido pelo login).
 * {@link #mockMvc} envia o access token do administrador de teste em toda requisição; {@link #mockMvcAnonimo} não
 * envia token; {@link #comToken(String)} monta um cliente autenticado com outro usuário.
 */
@SpringBootTest
public abstract class IntegracaoBase {

    /** Segredo e senha gerados a cada execução: nenhum valor fixo no código. */
    protected static final String SEGREDO_JWT = aleatorio(48);
    protected static final String ADMIN_EMAIL = "admin.testes@exemplo.com";
    protected static final String ADMIN_SENHA = "Adm-" + aleatorio(18) + "-x7Q";

    private static final Duration REUSO_DO_TOKEN_DO_ADMIN = Duration.ofMinutes(10);
    private static volatile String tokenDoAdmin;
    private static volatile Instant tokenDoAdminEmitidoEm = Instant.MIN;

    @Autowired
    private WebApplicationContext contexto;

    @Autowired
    protected AutenticacaoService autenticacaoService;

    @Autowired
    protected UsuarioService usuarioService;

    /** Autenticado como ADMIN. */
    protected MockMvc mockMvc;

    protected MockMvc mockMvcAnonimo;

    @DynamicPropertySource
    static void banco(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", PostgresEmbarcado::jdbcUrl);
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "20");
        registry.add("app.seguranca.jwt.segredo", () -> SEGREDO_JWT);
        registry.add("app.seguranca.admin-inicial.email", () -> ADMIN_EMAIL);
        registry.add("app.seguranca.admin-inicial.senha", () -> ADMIN_SENHA);
        // Todo o MockMvc chega do mesmo IP (127.0.0.1): o limite por IP é testado à parte, direto no componente.
        registry.add("app.seguranca.login.max-falhas-por-ip", () -> "0");
        registry.add("app.notificacoes.scheduler-habilitado", () -> "false");
    }

    @BeforeEach
    void prepararClientes() {
        mockMvcAnonimo = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        mockMvc = comToken(tokenDoAdmin());
    }

    /** Cliente que envia o access token informado em toda requisição. */
    protected MockMvc comToken(String accessToken) {
        return MockMvcBuilders.webAppContextSetup(contexto)
                .apply(springSecurity())
                .defaultRequest(get("/").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .build();
    }

    protected TokensResponse login(String email, String senha) {
        return autenticacaoService.login(new LoginRequest(email, senha));
    }

    /** Usuário fictício recém-criado com o papel e o vínculo informados. */
    protected Credenciais criarUsuario(Papel papel, Long pacienteId, Long medicoId) {
        String email = DadosFicticios.email(papel.name().toLowerCase());
        String senha = "Senha-" + aleatorio(12) + "1";
        long id = usuarioService.criar(new UsuarioRequest(email, senha, papel, pacienteId, medicoId)).id();
        return new Credenciais(id, email, senha);
    }

    /** Cliente autenticado como um novo usuário com o papel e o vínculo informados. */
    protected MockMvc autenticadoComo(Papel papel, Long pacienteId, Long medicoId) {
        Credenciais credenciais = criarUsuario(papel, pacienteId, medicoId);
        return comToken(login(credenciais.email(), credenciais.senha()).accessToken());
    }

    protected record Credenciais(long id, String email, String senha) {
    }

    /** O login usa BCrypt (lento de propósito); o token do admin é reaproveitado entre testes por alguns minutos. */
    private String tokenDoAdmin() {
        if (tokenDoAdmin == null || Instant.now().isAfter(tokenDoAdminEmitidoEm.plus(REUSO_DO_TOKEN_DO_ADMIN))) {
            tokenDoAdmin = login(ADMIN_EMAIL, ADMIN_SENHA).accessToken();
            tokenDoAdminEmitidoEm = Instant.now();
        }
        return tokenDoAdmin;
    }

    private static String aleatorio(int bytes) {
        byte[] valor = new byte[bytes];
        new SecureRandom().nextBytes(valor);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(valor);
    }

    /** Horário futuro "redondo" (dias à frente) para não depender do relógio real. */
    protected static OffsetDateTime daquiADias(int dias, int hora, int minuto) {
        return OffsetDateTime.now(ZoneOffset.ofHours(-3)).plusDays(dias)
                .withHour(hora).withMinute(minuto).truncatedTo(ChronoUnit.MINUTES);
    }

    protected ResultActions postJson(String url, String json) throws Exception {
        return mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    /** Paciente fictício já com o aceite dos documentos legais em vigor, pronto para agendar. */
    protected long criarPaciente() throws Exception {
        long id = criarPacienteSemAceites();
        aceitarDocumentosVigentes(id);
        return id;
    }

    protected long criarPacienteSemAceites() throws Exception {
        String json = """
                {"nome":"Paciente Fictício","cpf":"%s","email":"%s","telefone":"11987654321","dataNascimento":"1990-01-01"}
                """.formatted(DadosFicticios.cpf(), DadosFicticios.email("paciente"));
        return idDe(postJson("/api/pacientes", json).andExpect(status().isCreated()));
    }

    /** Aceita todas as versões em vigor que o paciente ainda não aceitou. */
    protected void aceitarDocumentosVigentes(long pacienteId) throws Exception {
        String pendencias = mockMvc.perform(get("/api/pacientes/{id}/aceites/pendencias", pacienteId))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> documentos = JsonPath.read(pendencias, "$[*].id");
        for (Number documento : documentos) {
            aceitar(pacienteId, documento.longValue()).andExpect(status().isCreated());
        }
    }

    protected ResultActions aceitar(long pacienteId, long documentoId) throws Exception {
        return postJson("/api/pacientes/" + pacienteId + "/aceites", """
                {"documentoId":%d}""".formatted(documentoId));
    }

    protected long criarMedico() throws Exception {
        String json = """
                {"nome":"Dra. Médica Fictícia","crm":"%s","especialidade":"CARDIOLOGIA","email":"%s"}
                """.formatted(DadosFicticios.crm(), DadosFicticios.email("medico"));
        return idDe(postJson("/api/medicos", json).andExpect(status().isCreated()));
    }

    protected ResultActions agendar(long pacienteId, long medicoId, OffsetDateTime inicio) throws Exception {
        return postJson("/api/consultas", """
                {"pacienteId":%d,"medicoId":%d,"inicio":"%s"}""".formatted(pacienteId, medicoId, inicio));
    }

    /** Cadastra uma versão fictícia (rascunho) com versão e conteúdo únicos. */
    protected long cadastrarDocumento(String tipo) throws Exception {
        int n = DadosFicticios.proximo();
        return cadastrarDocumento(tipo, "it-" + n, "Texto fictício nº " + n + " dos documentos legais de teste.");
    }

    protected long cadastrarDocumento(String tipo, String versao, String conteudo) throws Exception {
        String json = """
                {"tipo":"%s","versao":"%s","titulo":"Documento fictício %s","conteudo":"%s"}
                """.formatted(tipo, versao, versao,
                conteudo.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n"));
        return idDe(postJson("/api/documentos-legais", json).andExpect(status().isCreated()));
    }

    protected ResultActions ativar(long documentoId) throws Exception {
        return mockMvc.perform(post("/api/documentos-legais/{id}/ativacao", documentoId));
    }

    protected static long idDe(ResultActions resultado) throws Exception {
        Number id = JsonPath.read(resultado.andReturn().getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }
}
