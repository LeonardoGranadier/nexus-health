package com.exemplo.agendamento.security;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.Sessao;
import com.exemplo.agendamento.domain.Usuario;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Emite o access token (JWT HS256 de curta duração) e gera o refresh token (valor aleatório opaco, guardado no
 * banco só como hash SHA-256).
 */
@Component
public class TokenService {

    static final String CLAIM_PAPEL = "papel";
    static final String CLAIM_PACIENTE = "pacienteId";
    static final String CLAIM_MEDICO = "medicoId";
    static final String CLAIM_SESSAO = "sid";

    private static final SecureRandom ALEATORIO = new SecureRandom();

    private final JwtEncoder encoder;
    private final JwtProperties propriedades;

    public TokenService(JwtEncoder encoder, JwtProperties propriedades) {
        this.encoder = encoder;
        this.propriedades = propriedades;
    }

    public String emitirAccessToken(Usuario usuario, Sessao sessao, Instant agora) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(propriedades.emissor())
                .subject(String.valueOf(usuario.getId()))
                .id(UUID.randomUUID().toString())
                .issuedAt(agora)
                .expiresAt(agora.plus(propriedades.validadeAccessToken()))
                .claim(CLAIM_PAPEL, usuario.getPapel().name())
                .claim(CLAIM_SESSAO, sessao.getId().toString());
        if (usuario.getPacienteId() != null) {
            claims.claim(CLAIM_PACIENTE, usuario.getPacienteId());
        }
        if (usuario.getMedicoId() != null) {
            claims.claim(CLAIM_MEDICO, usuario.getMedicoId());
        }
        JwsHeader cabecalho = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(cabecalho, claims.build())).getTokenValue();
    }

    public String gerarRefreshToken() {
        byte[] bytes = new byte[32];
        ALEATORIO.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String hash(String refreshToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(refreshToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponível", e);
        }
    }

    /** Converte as claims de um access token já validado no usuário da requisição. */
    public static UsuarioLogado usuarioDe(Jwt jwt) {
        return new UsuarioLogado(
                Long.valueOf(jwt.getSubject()),
                Papel.valueOf(jwt.getClaimAsString(CLAIM_PAPEL)),
                comoLong(jwt.getClaim(CLAIM_PACIENTE)),
                comoLong(jwt.getClaim(CLAIM_MEDICO)),
                UUID.fromString(jwt.getClaimAsString(CLAIM_SESSAO)));
    }

    private static Long comoLong(Object valor) {
        return valor instanceof Number n ? n.longValue() : null;
    }
}
