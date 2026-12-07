package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.dto.TokensResponse;
import com.exemplo.agendamento.security.JwtProperties;
import com.exemplo.agendamento.security.TokenService;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.ResultActions;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regressão da NH-07A com JWT e banco reais: vínculo sessão × usuário, permissões pelo cadastro atual, limite de
 * tentativas de login, prazo absoluto da sessão e reuso de refresh token de qualquer geração.
 */
class FortalecimentoDaAutenticacaoIntegrationTest extends IntegracaoBase {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private JwtProperties jwtProperties;

    // --- vínculo entre sessão e usuário / permissões pelo estado atual ---

    @Test
    void tokenComSessaoDeOutroUsuarioERecusado() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        Credenciais admin = criarUsuario(Papel.ADMIN, null, null);
        String sessaoDaRecepcao = sessaoDo(login(recepcao.email(), recepcao.senha()).accessToken());

        // assinatura válida, sessão ativa, mas a sessão é de outro usuário
        String forjado = tokenAssinado(admin.id(), sessaoDaRecepcao, "ADMIN");

        comToken(forjado).perform(get("/api/auth/eu"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        comToken(forjado).perform(get("/api/usuarios")).andExpect(status().isUnauthorized());
    }

    @Test
    void papelForjadoNoTokenNaoConcedePermissao() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        String sessao = sessaoDo(login(recepcao.email(), recepcao.senha()).accessToken());

        var cliente = comToken(tokenAssinado(recepcao.id(), sessao, "ADMIN"));

        cliente.perform(get("/api/auth/eu"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.papel").value("RECEPCAO"));
        cliente.perform(get("/api/usuarios")).andExpect(status().isForbidden());
    }

    @Test
    void mudancaDePapelNoCadastroValeNaProximaRequisicao() throws Exception {
        Credenciais admin = criarUsuario(Papel.ADMIN, null, null);
        var cliente = comToken(login(admin.email(), admin.senha()).accessToken());
        cliente.perform(get("/api/usuarios")).andExpect(status().isOk());

        jdbc.update("UPDATE usuarios SET papel = 'RECEPCAO' WHERE id = ?", admin.id());

        // o mesmo access token, ainda dentro da validade, já não tem as permissões de ADMIN
        cliente.perform(get("/api/usuarios")).andExpect(status().isForbidden());
        cliente.perform(get("/api/auth/eu")).andExpect(jsonPath("$.papel").value("RECEPCAO"));
    }

    @Test
    void tokenSemSessaoOuComSubInvalidoERecusado() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        String sessao = sessaoDo(login(recepcao.email(), recepcao.senha()).accessToken());

        comToken(tokenAssinado(recepcao.id(), UUID.randomUUID().toString(), "RECEPCAO"))
                .perform(get("/api/auth/eu")).andExpect(status().isUnauthorized());
        comToken(tokenAssinado(recepcao.id(), "nao-e-uuid", "RECEPCAO"))
                .perform(get("/api/auth/eu")).andExpect(status().isUnauthorized());
        comToken(tokenComSub("nao-e-numero", sessao))
                .perform(get("/api/auth/eu")).andExpect(status().isUnauthorized());
    }

    // --- limite de tentativas de login ---

    @Test
    void excessoDeFalhasBloqueiaOLoginDoEmailCom429() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        Credenciais outra = criarUsuario(Papel.RECEPCAO, null, null);

        for (int i = 0; i < 5; i++) {
            loginHttp(recepcao.email(), recepcao.senha() + "x").andExpect(status().isUnauthorized());
        }

        // bloqueado até para a senha certa: o atacante não descobre a senha durante o bloqueio
        loginHttp(recepcao.email(), recepcao.senha())
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.title").value("Muitas tentativas"))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
        // e-mail com maiúsculas e espaços cai na mesma chave
        loginHttp("  " + recepcao.email().toUpperCase() + " ", recepcao.senha())
                .andExpect(status().isTooManyRequests());
        // outros e-mails seguem normais
        loginHttp(outra.email(), outra.senha()).andExpect(status().isOk());

        // passado o bloqueio, o login volta a funcionar
        jdbc.update("UPDATE tentativas_login SET janela_inicio = now() - interval '1 hour', "
                + "bloqueado_ate = now() - interval '1 second' WHERE chave = ?", chaveDoEmail(recepcao.email()));
        loginHttp(recepcao.email(), recepcao.senha()).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tentativas_login WHERE chave = ?", Integer.class,
                chaveDoEmail(recepcao.email()))).isZero();
    }

    @Test
    void emailInexistenteTambemEBloqueadoSemGuardarOEmail() throws Exception {
        String email = "ninguem." + UUID.randomUUID() + "@exemplo.com";
        for (int i = 0; i < 5; i++) {
            loginHttp(email, "Senha-Ficticia-123").andExpect(status().isUnauthorized());
        }
        loginHttp(email, "Senha-Ficticia-123").andExpect(status().isTooManyRequests());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM tentativas_login WHERE chave LIKE ?", Integer.class,
                "%" + email + "%")).isZero();
        assertThat(jdbc.queryForObject("SELECT falhas FROM tentativas_login WHERE chave = ?", Integer.class,
                chaveDoEmail(email))).isEqualTo(5);
    }

    @Test
    void sucessoAntesDoLimiteZeraAsFalhasDoEmail() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        for (int rodada = 0; rodada < 2; rodada++) {
            for (int i = 0; i < 4; i++) {
                loginHttp(recepcao.email(), recepcao.senha() + "x").andExpect(status().isUnauthorized());
            }
            loginHttp(recepcao.email(), recepcao.senha()).andExpect(status().isOk());
        }
    }

    // --- prazo absoluto da sessão ---

    @Test
    void renovacaoNaoPassaDoPrazoAbsoluto() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        TokensResponse tokens = login(recepcao.email(), recepcao.senha());
        UUID sessao = UUID.fromString(sessaoDo(tokens.accessToken()));
        assertThat(jdbc.queryForObject(
                "SELECT expira_absoluta_em = criada_em + interval '30 days' FROM sessoes WHERE id = ?",
                Boolean.class, sessao)).isTrue();

        // sessão aberta há quase 30 dias: falta 1 hora para o prazo absoluto
        jdbc.update("UPDATE sessoes SET criada_em = now() - interval '29 days 23 hours', "
                + "expira_absoluta_em = now() + interval '1 hour', expira_em = now() + interval '1 hour' "
                + "WHERE id = ?", sessao);

        String corpo = renovar(tokens.refreshToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshExpiraEmSegundos").value(lessThanOrEqualTo(3600)))
                .andReturn().getResponse().getContentAsString();
        assertThat(jdbc.queryForObject("SELECT expira_em <= expira_absoluta_em FROM sessoes WHERE id = ?",
                Boolean.class, sessao)).isTrue();

        // vencido o prazo absoluto, nem o access token nem o refresh token valem mais
        jdbc.update("UPDATE sessoes SET expira_absoluta_em = now() - interval '1 second', "
                + "expira_em = now() - interval '1 second' WHERE id = ?", sessao);
        comToken(JsonPath.read(corpo, "$.accessToken")).perform(get("/api/auth/eu"))
                .andExpect(status().isUnauthorized());
        renovar(JsonPath.read(corpo, "$.refreshToken")).andExpect(status().isUnauthorized());
    }

    @Test
    void bancoRecusaExpiracaoAlemDoPrazoAbsoluto() {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        UUID sessao = UUID.fromString(sessaoDo(login(recepcao.email(), recepcao.senha()).accessToken()));

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE sessoes SET expira_em = expira_absoluta_em + interval '1 second' WHERE id = ?", sessao))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_sessoes_prazo_absoluto");
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO tentativas_login (chave, falhas, janela_inicio) VALUES ('ip:teste', 0, now())"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_tentativas_login_falhas");
    }

    // --- reuso de refresh token ---

    @Test
    void reusoDeRefreshTokenDeDuasGeracoesAtrasRevogaASessao() throws Exception {
        Credenciais recepcao = criarUsuario(Papel.RECEPCAO, null, null);
        TokensResponse geracao0 = login(recepcao.email(), recepcao.senha());
        String geracao1 = refreshDe(renovar(geracao0.refreshToken()).andExpect(status().isOk()));
        String corpo2 = renovar(geracao1).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String geracao2 = JsonPath.read(corpo2, "$.refreshToken");
        String accessDaGeracao2 = JsonPath.read(corpo2, "$.accessToken");
        UUID sessao = UUID.fromString(sessaoDo(accessDaGeracao2));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sessoes_refresh_tokens_usados WHERE sessao_id = ?",
                Integer.class, sessao)).isEqualTo(2);

        // o token do login (duas trocas atrás) reaparece: vazamento
        renovar(geracao0.refreshToken()).andExpect(status().isUnauthorized());

        assertThat(jdbc.queryForObject("SELECT revogada_em IS NOT NULL FROM sessoes WHERE id = ?", Boolean.class,
                sessao)).isTrue();
        renovar(geracao2).andExpect(status().isUnauthorized());
        comToken(accessDaGeracao2).perform(get("/api/auth/eu")).andExpect(status().isUnauthorized());
        // outras sessões do usuário não são afetadas
        loginHttp(recepcao.email(), recepcao.senha()).andExpect(status().isOk());
    }

    // --- apoio ---

    private String tokenAssinado(long usuarioId, String sessao, String papel) {
        return assinar(JwtClaimsSet.builder()
                .issuer(jwtProperties.emissor())
                .subject(String.valueOf(usuarioId))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .claim("papel", papel)
                .claim("sid", sessao)
                .build());
    }

    private String tokenComSub(String sub, String sessao) {
        return assinar(JwtClaimsSet.builder()
                .issuer(jwtProperties.emissor())
                .subject(sub)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .claim("papel", "ADMIN")
                .claim("sid", sessao)
                .build());
    }

    /** Assina com o segredo de teste, como faria quem obtivesse o segredo ou um token alterado legítimo. */
    private static String assinar(JwtClaimsSet claims) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(SEGREDO_JWT.getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private static String sessaoDo(String accessToken) {
        String payload = new String(Base64.getUrlDecoder().decode(accessToken.split("\\.")[1]),
                StandardCharsets.UTF_8);
        return JsonPath.read(payload, "$.sid");
    }

    private static String chaveDoEmail(String email) {
        return "email:" + TokenService.hash(email.trim().toLowerCase(Locale.ROOT));
    }

    private static String refreshDe(ResultActions resultado) throws Exception {
        return JsonPath.read(resultado.andReturn().getResponse().getContentAsString(), "$.refreshToken");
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
}
