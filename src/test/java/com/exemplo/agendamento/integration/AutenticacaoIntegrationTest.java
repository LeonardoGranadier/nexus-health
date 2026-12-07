package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.dto.TokensResponse;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Login, renovação com rotação do refresh token, logout e revogação de sessões, com JWT e banco reais. */
class AutenticacaoIntegrationTest extends IntegracaoBase {

    private static final String CREDENCIAIS_INVALIDAS = "E-mail ou senha inválidos";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void loginDevolveParDeTokens() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);

        String corpo = loginHttp(recepcao.email(), recepcao.senha())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipo").value("Bearer"))
                .andExpect(jsonPath("$.expiraEmSegundos").value(900))
                .andExpect(jsonPath("$.refreshExpiraEmSegundos").value(604800))
                .andExpect(jsonPath("$.refreshToken").value(not(emptyOrNullString())))
                .andExpect(jsonPath("$.accessToken").value(matchesPattern("^[\\w-]+\\.[\\w-]+\\.[\\w-]+$")))
                .andReturn().getResponse().getContentAsString();

        String accessToken = JsonPath.read(corpo, "$.accessToken");
        assertThat(accessToken.split("\\.")).hasSize(3);
        comToken(accessToken).perform(get("/api/auth/eu"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(recepcao.id()))
                .andExpect(jsonPath("$.email").value(recepcao.email()))
                .andExpect(jsonPath("$.papel").value("RECEPCAO"));
    }

    @Test
    void loginAceitaEmailComMaiusculasEEspacos() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        loginHttp("  " + recepcao.email().toUpperCase() + " ", recepcao.senha()).andExpect(status().isOk());
    }

    @Test
    void senhaErradaEmailInexistenteEUsuarioDesativadoRespondemOMesmo401() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        Credenciais desativado = criarUsuario(Papel.RECEPCAO, null, null);
        mockMvc.perform(post("/api/usuarios/{id}/desativacao", desativado.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ativo").value(false));

        esperarCredenciaisInvalidas(loginHttp(recepcao.email(), recepcao.senha() + "x"));
        esperarCredenciaisInvalidas(loginHttp("ninguem.cadastrado@exemplo.com", recepcao.senha()));
        esperarCredenciaisInvalidas(loginHttp(desativado.email(), desativado.senha()));
    }

    @Test
    void requisicaoSemTokenResponde401ComWwwAuthenticate() throws Exception {
        mockMvcAnonimo.perform(get("/api/consultas"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Não autenticado"));
    }

    @Test
    void tokenAdulteradoOuMalformadoResponde401() throws Exception {
        Credenciais paciente = criarUsuario(Papel.PACIENTE, criarPacienteSemAceites(), null);
        String token = login(paciente.email(), paciente.senha()).accessToken();
        String[] partes = token.split("\\.");

        // troca o papel no payload mantendo a assinatura original
        String payload = new String(Base64.getUrlDecoder().decode(partes[1]), StandardCharsets.UTF_8);
        assertThat(payload).contains("\"PACIENTE\"");
        String payloadAdulterado = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.replace("\"PACIENTE\"", "\"ADMIN\"").getBytes(StandardCharsets.UTF_8));
        String adulterado = partes[0] + "." + payloadAdulterado + "." + partes[2];

        comToken(adulterado).perform(get("/api/pacientes"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        comToken("isto-nao-e-um-jwt").perform(get("/api/consultas"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        // o token original continua válido
        comToken(token).perform(get("/api/consultas")).andExpect(status().isOk());
    }

    @Test
    void renovacaoDevolveParNovoEInvalidaORefreshAntigo() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        TokensResponse inicial = login(recepcao.email(), recepcao.senha());

        String corpo = renovar(inicial.refreshToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipo").value("Bearer"))
                .andReturn().getResponse().getContentAsString();
        String novoAccess = JsonPath.read(corpo, "$.accessToken");
        String novoRefresh = JsonPath.read(corpo, "$.refreshToken");
        assertThat(novoRefresh).isNotEqualTo(inicial.refreshToken());
        assertThat(novoAccess).isNotEqualTo(inicial.accessToken());

        comToken(novoAccess).perform(get("/api/auth/eu")).andExpect(status().isOk());

        renovar(inicial.refreshToken())
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
    }

    @Test
    void reusoDoRefreshAntigoRevogaASessaoInteira() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        TokensResponse inicial = login(recepcao.email(), recepcao.senha());
        String corpo = renovar(inicial.refreshToken()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String novoAccess = JsonPath.read(corpo, "$.accessToken");
        String novoRefresh = JsonPath.read(corpo, "$.refreshToken");

        // reapresentar o refresh já trocado (token vazado) derruba a sessão
        renovar(inicial.refreshToken()).andExpect(status().isUnauthorized());

        renovar(novoRefresh).andExpect(status().isUnauthorized());
        comToken(novoAccess).perform(get("/api/auth/eu")).andExpect(status().isUnauthorized());
        comToken(inicial.accessToken()).perform(get("/api/auth/eu")).andExpect(status().isUnauthorized());

        // outra sessão do mesmo usuário não é afetada
        TokensResponse outra = login(recepcao.email(), recepcao.senha());
        comToken(outra.accessToken()).perform(get("/api/auth/eu")).andExpect(status().isOk());
    }

    @Test
    void logoutEncerraAccessERefreshDaSessao() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        TokensResponse sessao = login(recepcao.email(), recepcao.senha());
        TokensResponse outraSessao = login(recepcao.email(), recepcao.senha());
        var cliente = comToken(sessao.accessToken());

        cliente.perform(get("/api/auth/eu")).andExpect(status().isOk());
        cliente.perform(post("/api/auth/logout")).andExpect(status().isNoContent());

        cliente.perform(get("/api/auth/eu"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        renovar(sessao.refreshToken()).andExpect(status().isUnauthorized());
        // o logout encerra só a sessão do token usado
        comToken(outraSessao.accessToken()).perform(get("/api/auth/eu")).andExpect(status().isOk());
    }

    @Test
    void logoutSemTokenResponde401() throws Exception {
        mockMvcAnonimo.perform(post("/api/auth/logout")).andExpect(status().isUnauthorized());
    }

    @Test
    void desativarUsuarioDerrubaOTokenNaHora() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        TokensResponse tokens = login(recepcao.email(), recepcao.senha());
        var cliente = comToken(tokens.accessToken());
        cliente.perform(get("/api/consultas")).andExpect(status().isOk());

        mockMvc.perform(post("/api/usuarios/{id}/desativacao", recepcao.id())).andExpect(status().isOk());

        cliente.perform(get("/api/consultas")).andExpect(status().isUnauthorized());
        renovar(tokens.refreshToken()).andExpect(status().isUnauthorized());
        esperarCredenciaisInvalidas(loginHttp(recepcao.email(), recepcao.senha()));

        mockMvc.perform(post("/api/usuarios/{id}/reativacao", recepcao.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ativo").value(true));
        loginHttp(recepcao.email(), recepcao.senha()).andExpect(status().isOk());
        // a sessão antiga continua encerrada mesmo após a reativação
        cliente.perform(get("/api/consultas")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminNaoDesativaOProprioUsuario() throws Exception {
        Credenciais admin = criarUsuario(Papel.ADMIN, null, null);
        comToken(login(admin.email(), admin.senha()).accessToken())
                .perform(post("/api/usuarios/{id}/desativacao", admin.id()))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void senhaEGravadaComoHashBcrypt() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);

        String hash = jdbcTemplate.queryForObject("SELECT senha_hash FROM usuarios WHERE id = ?", String.class,
                recepcao.id());

        assertThat(hash).startsWith("$2").hasSize(60).doesNotContain(recepcao.senha());
        mockMvc.perform(get("/api/usuarios/{id}", recepcao.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.senha").doesNotExist())
                .andExpect(jsonPath("$.senhaHash").doesNotExist());
    }

    @Test
    void bancoRecusaSenhaQueNaoSejaBcrypt() {
        assertThatThrownBy(() -> jdbcTemplate.update(
                        "UPDATE usuarios SET senha_hash = ? WHERE email = ?", "texto-puro-123", ADMIN_EMAIL))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void swaggerEPublicoEDeclaraOEsquemaBearer() throws Exception {
        mockMvcAnonimo.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth").exists())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.security[0].bearerAuth").exists())
                .andExpect(jsonPath("$.paths['/api/auth/login'].post.security").isEmpty())
                // o usuário logado vem do token, não é parâmetro da API
                .andExpect(jsonPath("$.paths['/api/consultas'].post.parameters").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/auth/logout'].post.parameters").doesNotExist());
    }

    @Test
    void documentosVigentesSaoPublicos() throws Exception {
        mockMvcAnonimo.perform(get("/api/documentos-legais/vigentes")).andExpect(status().isOk());
    }

    private ResultActions loginHttp(String email, String senha) throws Exception {
        return mockMvcAnonimo.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email":"%s","senha":"%s"}""".formatted(email, senha)));
    }

    private ResultActions renovar(String refreshToken) throws Exception {
        return mockMvcAnonimo.perform(post("/api/auth/renovacao").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"refreshToken":"%s"}""".formatted(refreshToken)));
    }

    private static void esperarCredenciaisInvalidas(ResultActions resultado) throws Exception {
        resultado.andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.detail").value(CREDENCIAIS_INVALIDAS))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }
}
