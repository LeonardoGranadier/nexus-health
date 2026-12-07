package com.exemplo.agendamento.security;

import com.exemplo.agendamento.domain.Usuario;
import com.exemplo.agendamento.repository.SessaoRepository;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Depois de validar assinatura, prazo e emissor, confere no banco que a sessão do token ({@code sid}) está ativa e
 * pertence ao usuário do token ({@code sub}). Papel e vínculos (paciente/médico) passam a ser os do cadastro atual:
 * claims forjadas ou desatualizadas não concedem permissão, e mudanças no cadastro valem na próxima requisição.
 */
class DecodificadorComSessaoAtiva implements JwtDecoder {

    private static final String SESSAO_ENCERRADA = "Sessão encerrada";

    private final JwtDecoder assinatura;
    private final SessaoRepository sessaoRepository;
    private final Clock clock;

    DecodificadorComSessaoAtiva(JwtDecoder assinatura, SessaoRepository sessaoRepository, Clock clock) {
        this.assinatura = assinatura;
        this.sessaoRepository = sessaoRepository;
        this.clock = clock;
    }

    @Override
    public Jwt decode(String token) throws JwtException {
        Jwt jwt = assinatura.decode(token);
        Usuario usuario = usuarioDaSessao(jwt).orElseThrow(() -> new BadJwtException(SESSAO_ENCERRADA));
        return Jwt.withTokenValue(jwt.getTokenValue())
                .headers(cabecalhos -> cabecalhos.putAll(jwt.getHeaders()))
                .claims(claims -> atualizar(claims, jwt, usuario))
                .build();
    }

    private Optional<Usuario> usuarioDaSessao(Jwt jwt) {
        try {
            UUID sessaoId = UUID.fromString(jwt.getClaimAsString(TokenService.CLAIM_SESSAO));
            Long usuarioId = Long.valueOf(jwt.getSubject());
            return sessaoRepository.usuarioDaSessaoAtiva(sessaoId, usuarioId, clock.instant());
        } catch (IllegalArgumentException | NullPointerException e) {
            return Optional.empty();
        }
    }

    private static void atualizar(Map<String, Object> claims, Jwt jwt, Usuario usuario) {
        claims.putAll(jwt.getClaims());
        claims.put(TokenService.CLAIM_PAPEL, usuario.getPapel().name());
        claims.remove(TokenService.CLAIM_PACIENTE);
        claims.remove(TokenService.CLAIM_MEDICO);
        if (usuario.getPacienteId() != null) {
            claims.put(TokenService.CLAIM_PACIENTE, usuario.getPacienteId());
        }
        if (usuario.getMedicoId() != null) {
            claims.put(TokenService.CLAIM_MEDICO, usuario.getMedicoId());
        }
    }
}
