package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.RefreshTokenUsado;
import com.exemplo.agendamento.domain.Sessao;
import com.exemplo.agendamento.domain.Usuario;
import com.exemplo.agendamento.dto.LoginRequest;
import com.exemplo.agendamento.dto.TokensResponse;
import com.exemplo.agendamento.dto.UsuarioResponse;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.repository.RefreshTokenUsadoRepository;
import com.exemplo.agendamento.repository.SessaoRepository;
import com.exemplo.agendamento.repository.UsuarioRepository;
import com.exemplo.agendamento.security.JwtProperties;
import com.exemplo.agendamento.security.LimiteDeTentativasDeLogin;
import com.exemplo.agendamento.security.SessaoProperties;
import com.exemplo.agendamento.security.TokenService;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;

/**
 * Login, renovação e logout.
 * <p>
 * Cada login abre uma {@link Sessao}. A renovação troca o refresh token (rotação): o token usado deixa de valer e
 * vai para o histórico da sessão. Reapresentar qualquer refresh token já trocado indica vazamento; a sessão inteira
 * é revogada. A sessão tem prazo absoluto ({@link SessaoProperties}), que a renovação não estende.
 * <p>
 * O login é limitado por e-mail e por IP ({@link LimiteDeTentativasDeLogin}).
 */
@Service
public class AutenticacaoService {

    private static final Logger log = LoggerFactory.getLogger(AutenticacaoService.class);

    static final String CREDENCIAIS_INVALIDAS = "E-mail ou senha inválidos";
    static final String SESSAO_INVALIDA = "Refresh token inválido, expirado ou já utilizado";

    private final UsuarioRepository usuarioRepository;
    private final SessaoRepository sessaoRepository;
    private final RefreshTokenUsadoRepository refreshTokenUsadoRepository;
    private final LimiteDeTentativasDeLogin limiteDeTentativas;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final JwtProperties propriedades;
    private final SessaoProperties propriedadesDaSessao;
    private final Clock clock;
    private final ZoneId zonaDeExibicao;
    /** Hash de comparação para e-mail inexistente: o tempo de resposta não revela quais e-mails têm conta. */
    private final String hashDeComparacao;

    public AutenticacaoService(UsuarioRepository usuarioRepository, SessaoRepository sessaoRepository,
                               RefreshTokenUsadoRepository refreshTokenUsadoRepository,
                               LimiteDeTentativasDeLogin limiteDeTentativas, PasswordEncoder passwordEncoder,
                               TokenService tokenService, JwtProperties propriedades,
                               SessaoProperties propriedadesDaSessao, Clock clock, ZoneId zonaDeExibicao) {
        this.usuarioRepository = usuarioRepository;
        this.sessaoRepository = sessaoRepository;
        this.refreshTokenUsadoRepository = refreshTokenUsadoRepository;
        this.limiteDeTentativas = limiteDeTentativas;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.propriedades = propriedades;
        this.propriedadesDaSessao = propriedadesDaSessao;
        this.clock = clock;
        this.zonaDeExibicao = zonaDeExibicao;
        this.hashDeComparacao = passwordEncoder.encode(tokenService.gerarRefreshToken());
    }

    /** Login sem IP conhecido: vale só o limite por e-mail. */
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public TokensResponse login(LoginRequest request) {
        return login(request, null);
    }

    /**
     * Sem rollback no 401: a falha precisa ficar registrada no contador de tentativas.
     *
     * @param ip endereço do cliente, para o limite por IP (opcional)
     */
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public TokensResponse login(LoginRequest request, String ip) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        Instant agora = agora();
        limiteDeTentativas.verificar(email, ip, agora);
        Optional<Usuario> encontrado = usuarioRepository.findByEmail(email);
        boolean senhaConfere = passwordEncoder.matches(request.senha(),
                encontrado.map(Usuario::getSenhaHash).orElse(hashDeComparacao));
        if (encontrado.isEmpty() || !senhaConfere || !encontrado.get().isAtivo()) {
            log.info("Login recusado");
            limiteDeTentativas.registrarFalha(email, ip, agora);
            throw new BadCredentialsException(CREDENCIAIS_INVALIDAS);
        }
        limiteDeTentativas.registrarSucesso(email);
        Usuario usuario = encontrado.get();
        String refreshToken = tokenService.gerarRefreshToken();
        Sessao sessao = sessaoRepository.save(new Sessao(usuario, TokenService.hash(refreshToken), agora,
                propriedades.validadeRefreshToken(), propriedadesDaSessao.duracaoMaxima()));
        return tokens(usuario, sessao, refreshToken, agora);
    }

    /**
     * Troca o refresh token por um novo par. Sem rollback no 401: a revogação por reuso precisa ser gravada.
     */
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public TokensResponse renovar(String refreshToken) {
        String hash = TokenService.hash(refreshToken);
        Instant agora = agora();
        Optional<Sessao> encontrada = sessaoRepository.findByRefreshTokenHashParaAtualizacao(hash);
        if (encontrada.isEmpty()) {
            revogarSeReutilizado(hash, agora);
            throw new BadCredentialsException(SESSAO_INVALIDA);
        }
        Sessao sessao = encontrada.get();
        if (!sessao.isAtivaEm(agora)) {
            throw new BadCredentialsException(SESSAO_INVALIDA);
        }
        String novoRefreshToken = tokenService.gerarRefreshToken();
        refreshTokenUsadoRepository.save(new RefreshTokenUsado(sessao.getRefreshTokenHash(), sessao.getId(), agora));
        sessao.renovar(TokenService.hash(novoRefreshToken), agora, propriedades.validadeRefreshToken());
        return tokens(sessao.getUsuario(), sessao, novoRefreshToken, agora);
    }

    /** Refresh token de qualquer geração anterior da sessão: vazamento; a sessão é revogada. */
    private void revogarSeReutilizado(String hash, Instant agora) {
        refreshTokenUsadoRepository.findById(hash)
                .map(RefreshTokenUsado::getSessaoId)
                .flatMap(sessaoRepository::findByIdParaAtualizacao)
                .ifPresent(sessao -> {
                    log.warn("Refresh token reutilizado; sessão {} revogada", sessao.getId());
                    sessao.revogar(agora);
                });
    }

    /** Encerra a sessão do token usado: o access token e o refresh token dela param de valer na hora. */
    @Transactional
    public void logout(UsuarioLogado usuario) {
        sessaoRepository.findById(usuario.sessaoId()).ifPresent(sessao -> sessao.revogar(agora()));
    }

    @Transactional(readOnly = true)
    public UsuarioResponse eu(UsuarioLogado usuario) {
        return usuarioRepository.findById(usuario.id())
                .map(u -> UsuarioResponse.de(u, zonaDeExibicao))
                .orElseThrow(() -> new RecursoNaoEncontradoException("Usuário", usuario.id()));
    }

    private TokensResponse tokens(Usuario usuario, Sessao sessao, String refreshToken, Instant agora) {
        String accessToken = tokenService.emitirAccessToken(usuario, sessao, agora);
        return TokensResponse.de(accessToken, propriedades.validadeAccessToken(), refreshToken,
                Duration.between(agora, sessao.getExpiraEm()));
    }

    private Instant agora() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
