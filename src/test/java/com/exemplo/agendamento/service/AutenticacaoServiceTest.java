package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.RefreshTokenUsado;
import com.exemplo.agendamento.domain.Sessao;
import com.exemplo.agendamento.domain.Usuario;
import com.exemplo.agendamento.dto.LoginRequest;
import com.exemplo.agendamento.dto.TokensResponse;
import com.exemplo.agendamento.exception.LoginBloqueadoException;
import com.exemplo.agendamento.repository.RefreshTokenUsadoRepository;
import com.exemplo.agendamento.repository.SessaoRepository;
import com.exemplo.agendamento.repository.UsuarioRepository;
import com.exemplo.agendamento.security.JwtProperties;
import com.exemplo.agendamento.security.LimiteDeTentativasDeLogin;
import com.exemplo.agendamento.security.SessaoProperties;
import com.exemplo.agendamento.security.TokenService;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AutenticacaoServiceTest {

    private static final Instant AGORA = Instant.parse("2030-01-10T12:00:00Z");
    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final String EMAIL = "maria@exemplo.com";
    private static final String SENHA = "Senha-ficticia-123";
    private static final String CREDENCIAIS_INVALIDAS = "E-mail ou senha inválidos";
    private static final Duration DURACAO_MAXIMA = Duration.ofDays(30);
    private static final String IP = "203.0.113.10";

    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private SessaoRepository sessaoRepository;
    @Mock
    private RefreshTokenUsadoRepository refreshTokenUsadoRepository;
    @Mock
    private LimiteDeTentativasDeLogin limiteDeTentativas;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private JwtProperties propriedades;
    private AutenticacaoService service;
    private Usuario usuario;

    @BeforeEach
    void setUp() {
        propriedades = new JwtProperties(segredoAleatorio(), "agendamento-consultas", Duration.ofMinutes(15),
                Duration.ofDays(7));
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(
                new SecretKeySpec(propriedades.segredo().getBytes(StandardCharsets.UTF_8), "HmacSHA256")));
        service = new AutenticacaoService(usuarioRepository, sessaoRepository, refreshTokenUsadoRepository,
                limiteDeTentativas, passwordEncoder, new TokenService(encoder, propriedades), propriedades,
                new SessaoProperties(DURACAO_MAXIMA), Clock.fixed(AGORA, ZoneOffset.UTC), ZONA);
        usuario = new Usuario(EMAIL, passwordEncoder.encode(SENHA), Papel.PACIENTE, 1L, null, AGORA);
        ReflectionTestUtils.setField(usuario, "id", 30L);
    }

    /** Segredo de teste gerado a cada execução: nenhum segredo fixo no código. */
    private static String segredoAleatorio() {
        byte[] bytes = new byte[48];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static String hashAtual(Sessao sessao) {
        return (String) ReflectionTestUtils.getField(sessao, "refreshTokenHash");
    }

    private static String hashAnterior(Sessao sessao) {
        return (String) ReflectionTestUtils.getField(sessao, "refreshTokenAnteriorHash");
    }

    private Sessao sessaoCom(String refreshToken) {
        return sessaoCriadaEm(AGORA.minus(Duration.ofHours(1)), refreshToken);
    }

    private Sessao sessaoCriadaEm(Instant criadaEm, String refreshToken) {
        return new Sessao(usuario, TokenService.hash(refreshToken), criadaEm, Duration.ofDays(7), DURACAO_MAXIMA);
    }

    /** Simula o histórico de refresh tokens usados: o que o serviço gravar passa a ser encontrado. */
    private void historicoDeUsadosEmMemoria(Sessao sessao) {
        Map<String, RefreshTokenUsado> usados = new HashMap<>();
        when(refreshTokenUsadoRepository.save(any(RefreshTokenUsado.class))).thenAnswer(inv -> {
            RefreshTokenUsado usado = inv.getArgument(0);
            usados.put(usado.getRefreshTokenHash(), usado);
            return usado;
        });
        when(refreshTokenUsadoRepository.findById(any()))
                .thenAnswer(inv -> Optional.ofNullable(usados.get(inv.<String>getArgument(0))));
        when(sessaoRepository.findByIdParaAtualizacao(sessao.getId())).thenReturn(Optional.of(sessao));
    }

    @Test
    void loginCriaSessaoComHashDoRefreshToken() {
        when(usuarioRepository.findByEmail(EMAIL)).thenReturn(Optional.of(usuario));
        when(sessaoRepository.save(any(Sessao.class))).thenAnswer(inv -> inv.getArgument(0));

        TokensResponse tokens = service.login(new LoginRequest("  Maria@Exemplo.COM ", SENHA));

        ArgumentCaptor<Sessao> captor = ArgumentCaptor.forClass(Sessao.class);
        verify(sessaoRepository).save(captor.capture());
        Sessao sessao = captor.getValue();
        assertThat(sessao.getUsuario()).isSameAs(usuario);
        assertThat(sessao.getExpiraEm()).isEqualTo(AGORA.plus(Duration.ofDays(7)));
        assertThat(sessao.getExpiraAbsolutaEm()).isEqualTo(AGORA.plus(DURACAO_MAXIMA));
        assertThat(sessao.getRevogadaEm()).isNull();
        assertThat(hashAtual(sessao)).isEqualTo(TokenService.hash(tokens.refreshToken()))
                .isNotEqualTo(tokens.refreshToken());

        assertThat(tokens.tipo()).isEqualTo("Bearer");
        assertThat(tokens.accessToken()).isNotBlank().contains(".");
        assertThat(tokens.expiraEmSegundos()).isEqualTo(Duration.ofMinutes(15).toSeconds());
        assertThat(tokens.refreshExpiraEmSegundos()).isEqualTo(Duration.ofDays(7).toSeconds());
    }

    @Test
    void senhaErradaRecusaComMensagemGenerica() {
        when(usuarioRepository.findByEmail(EMAIL)).thenReturn(Optional.of(usuario));

        assertThatThrownBy(() -> service.login(new LoginRequest(EMAIL, "Senha-errada-456")))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage(CREDENCIAIS_INVALIDAS);
        verify(sessaoRepository, never()).save(any());
    }

    @Test
    void emailInexistenteRecusaComAMesmaMensagem() {
        when(usuarioRepository.findByEmail("ninguem@exemplo.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(new LoginRequest("ninguem@exemplo.com", SENHA)))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage(CREDENCIAIS_INVALIDAS);
        verify(sessaoRepository, never()).save(any());
    }

    @Test
    void usuarioInativoRecusaComAMesmaMensagem() {
        usuario.desativar();
        when(usuarioRepository.findByEmail(EMAIL)).thenReturn(Optional.of(usuario));

        assertThatThrownBy(() -> service.login(new LoginRequest(EMAIL, SENHA)))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage(CREDENCIAIS_INVALIDAS);
        verify(sessaoRepository, never()).save(any());
    }

    @Test
    void renovarRotacionaORefreshToken() {
        Sessao sessao = sessaoCom("refresh-ficticio-antigo");
        when(sessaoRepository.findByRefreshTokenHashParaAtualizacao(TokenService.hash("refresh-ficticio-antigo")))
                .thenReturn(Optional.of(sessao));

        TokensResponse tokens = service.renovar("refresh-ficticio-antigo");

        assertThat(tokens.refreshToken()).isNotBlank().isNotEqualTo("refresh-ficticio-antigo");
        assertThat(tokens.accessToken()).isNotBlank();
        assertThat(hashAtual(sessao)).isEqualTo(TokenService.hash(tokens.refreshToken()));
        assertThat(hashAnterior(sessao)).isEqualTo(TokenService.hash("refresh-ficticio-antigo"));
        assertThat(sessao.getExpiraEm()).isEqualTo(AGORA.plus(Duration.ofDays(7)));
        assertThat(sessao.getRevogadaEm()).isNull();
        ArgumentCaptor<RefreshTokenUsado> usado = ArgumentCaptor.forClass(RefreshTokenUsado.class);
        verify(refreshTokenUsadoRepository).save(usado.capture());
        assertThat(usado.getValue().getRefreshTokenHash()).isEqualTo(TokenService.hash("refresh-ficticio-antigo"));
        assertThat(usado.getValue().getSessaoId()).isEqualTo(sessao.getId());
    }

    @Test
    void reusoDeRefreshTokenJaTrocadoRevogaASessao() {
        Sessao sessao = sessaoCom("refresh-ficticio-antigo");
        historicoDeUsadosEmMemoria(sessao);
        when(sessaoRepository.findByRefreshTokenHashParaAtualizacao(TokenService.hash("refresh-ficticio-antigo")))
                .thenReturn(Optional.of(sessao), Optional.empty());
        service.renovar("refresh-ficticio-antigo");

        assertThatThrownBy(() -> service.renovar("refresh-ficticio-antigo"))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("já utilizado");
        assertThat(sessao.getRevogadaEm()).isEqualTo(AGORA);
        assertThat(sessao.isAtivaEm(AGORA)).isFalse();
    }

    @Test
    void renovarComTokenDesconhecidoRecusa() {
        when(sessaoRepository.findByRefreshTokenHashParaAtualizacao(any())).thenReturn(Optional.empty());
        when(refreshTokenUsadoRepository.findById(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.renovar("refresh-ficticio-desconhecido"))
                .isInstanceOf(BadCredentialsException.class);
        verify(sessaoRepository, never()).findByIdParaAtualizacao(any());
    }

    @Test
    void renovarSessaoRevogadaOuDeUsuarioInativoRecusa() {
        Sessao revogada = sessaoCom("refresh-ficticio-1");
        revogada.revogar(AGORA.minusSeconds(60));
        when(sessaoRepository.findByRefreshTokenHashParaAtualizacao(TokenService.hash("refresh-ficticio-1")))
                .thenReturn(Optional.of(revogada));

        assertThatThrownBy(() -> service.renovar("refresh-ficticio-1"))
                .isInstanceOf(BadCredentialsException.class);
        assertThat(hashAtual(revogada)).isEqualTo(TokenService.hash("refresh-ficticio-1"));

        Sessao deInativo = sessaoCom("refresh-ficticio-2");
        usuario.desativar();
        when(sessaoRepository.findByRefreshTokenHashParaAtualizacao(TokenService.hash("refresh-ficticio-2")))
                .thenReturn(Optional.of(deInativo));

        assertThatThrownBy(() -> service.renovar("refresh-ficticio-2"))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void logoutRevogaASessaoDoToken() {
        Sessao sessao = sessaoCom("refresh-ficticio");
        when(sessaoRepository.findById(sessao.getId())).thenReturn(Optional.of(sessao));

        service.logout(new UsuarioLogado(30L, Papel.PACIENTE, 1L, null, sessao.getId()));

        assertThat(sessao.getRevogadaEm()).isEqualTo(AGORA);
    }

    @Test
    void loginBloqueadoNaoConsultaUsuarioNemCriaSessao() {
        doThrow(new LoginBloqueadoException(Duration.ofMinutes(10)))
                .when(limiteDeTentativas).verificar(EMAIL, IP, AGORA);

        assertThatThrownBy(() -> service.login(new LoginRequest(EMAIL, SENHA), IP))
                .isInstanceOf(LoginBloqueadoException.class);
        verifyNoInteractions(usuarioRepository, sessaoRepository);
        verify(limiteDeTentativas, never()).registrarFalha(any(), any(), any());
    }

    @Test
    void loginComFalhaRegistraEmailNormalizadoEIp() {
        when(usuarioRepository.findByEmail(EMAIL)).thenReturn(Optional.of(usuario));

        assertThatThrownBy(() -> service.login(new LoginRequest(" Maria@Exemplo.com", "Senha-errada-456"), IP))
                .isInstanceOf(BadCredentialsException.class);
        verify(limiteDeTentativas).verificar(EMAIL, IP, AGORA);
        verify(limiteDeTentativas).registrarFalha(EMAIL, IP, AGORA);
        verify(limiteDeTentativas, never()).registrarSucesso(any());
    }

    @Test
    void loginComEmailInexistenteTambemContaFalha() {
        when(usuarioRepository.findByEmail("ninguem@exemplo.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(new LoginRequest("ninguem@exemplo.com", SENHA), IP))
                .isInstanceOf(BadCredentialsException.class);
        verify(limiteDeTentativas).registrarFalha("ninguem@exemplo.com", IP, AGORA);
    }

    @Test
    void loginComSucessoZeraAsFalhasDoEmail() {
        when(usuarioRepository.findByEmail(EMAIL)).thenReturn(Optional.of(usuario));
        when(sessaoRepository.save(any(Sessao.class))).thenAnswer(inv -> inv.getArgument(0));

        service.login(new LoginRequest(EMAIL, SENHA));

        verify(limiteDeTentativas).verificar(eq(EMAIL), isNull(), eq(AGORA));
        verify(limiteDeTentativas).registrarSucesso(EMAIL);
        verify(limiteDeTentativas, never()).registrarFalha(any(), any(), any());
    }

    @Test
    void renovarNaoEstendeASessaoAlemDoPrazoAbsoluto() {
        // login há 29 dias, renovada em dia desde então
        Instant criadaEm = AGORA.minus(Duration.ofDays(29));
        Sessao sessao = sessaoCriadaEm(criadaEm, "refresh-ficticio-1");
        sessao.renovar(TokenService.hash("refresh-ficticio-velho"), AGORA.minus(Duration.ofDays(1)),
                Duration.ofDays(7));
        when(sessaoRepository.findByRefreshTokenHashParaAtualizacao(TokenService.hash("refresh-ficticio-velho")))
                .thenReturn(Optional.of(sessao));

        TokensResponse tokens = service.renovar("refresh-ficticio-velho");

        assertThat(sessao.getExpiraEm()).isEqualTo(criadaEm.plus(DURACAO_MAXIMA))
                .isBefore(AGORA.plus(Duration.ofDays(7)));
        assertThat(tokens.refreshExpiraEmSegundos()).isEqualTo(Duration.ofDays(1).toSeconds());
    }

    @Test
    void sessaoAlemDoPrazoAbsolutoNaoRenova() {
        // renovada sempre em dia, mas o login foi há mais de 30 dias
        Instant criadaEm = AGORA.minus(DURACAO_MAXIMA).minusSeconds(1);
        Sessao sessao = sessaoCriadaEm(criadaEm, "refresh-ficticio-1");
        sessao.renovar(TokenService.hash("refresh-ficticio-vencido"), AGORA.minus(Duration.ofDays(1)),
                Duration.ofDays(7));
        assertThat(sessao.getExpiraEm()).isEqualTo(criadaEm.plus(DURACAO_MAXIMA)).isBefore(AGORA);
        when(sessaoRepository.findByRefreshTokenHashParaAtualizacao(TokenService.hash("refresh-ficticio-vencido")))
                .thenReturn(Optional.of(sessao));

        assertThatThrownBy(() -> service.renovar("refresh-ficticio-vencido"))
                .isInstanceOf(BadCredentialsException.class);
        verify(refreshTokenUsadoRepository, never()).save(any());
    }

    @Test
    void reusoDeRefreshTokenDeDuasGeracoesAtrasRevogaASessao() {
        Sessao sessao = sessaoCom("refresh-ficticio-geracao-1");
        historicoDeUsadosEmMemoria(sessao);
        when(sessaoRepository.findByRefreshTokenHashParaAtualizacao(any())).thenAnswer(inv ->
                inv.<String>getArgument(0).equals(hashAtual(sessao)) ? Optional.of(sessao) : Optional.empty());

        String geracao2 = service.renovar("refresh-ficticio-geracao-1").refreshToken();
        service.renovar(geracao2);
        assertThat(sessao.getRevogadaEm()).isNull();

        assertThatThrownBy(() -> service.renovar("refresh-ficticio-geracao-1"))
                .isInstanceOf(BadCredentialsException.class);
        assertThat(sessao.getRevogadaEm()).isEqualTo(AGORA);
    }
}
