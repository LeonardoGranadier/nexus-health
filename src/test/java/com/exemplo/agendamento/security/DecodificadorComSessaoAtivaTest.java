package com.exemplo.agendamento.security;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.Usuario;
import com.exemplo.agendamento.repository.SessaoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DecodificadorComSessaoAtivaTest {

    private static final Instant AGORA = Instant.parse("2030-03-04T12:00:00Z");
    private static final UUID SESSAO = UUID.fromString("5f0c3c84-2a51-4d7e-9a8c-0e6a1b2c3d4e");
    private static final String TOKEN = "token-ficticio";

    @Mock
    private JwtDecoder assinatura;

    @Mock
    private SessaoRepository sessaoRepository;

    private DecodificadorComSessaoAtiva decodificador;

    @BeforeEach
    void setUp() {
        decodificador = new DecodificadorComSessaoAtiva(assinatura, sessaoRepository,
                Clock.fixed(AGORA, ZoneOffset.UTC));
    }

    private static Jwt.Builder jwt(String sub, String sid) {
        return Jwt.withTokenValue(TOKEN).header("alg", "HS256").subject(sub).claim("sid", sid)
                .issuedAt(AGORA.minusSeconds(60)).expiresAt(AGORA.plusSeconds(840));
    }

    private static Usuario usuario(long id, Papel papel, Long pacienteId, Long medicoId) {
        Usuario usuario = new Usuario("usuario." + id + "@exemplo.com", "hash", papel, pacienteId, medicoId, AGORA);
        ReflectionTestUtils.setField(usuario, "id", id);
        return usuario;
    }

    @Test
    void papelEVinculosVemDoCadastroNaoDasClaims() {
        when(assinatura.decode(TOKEN)).thenReturn(jwt("30", SESSAO.toString())
                .claim("papel", "ADMIN").claim("medicoId", 99L).build());
        when(sessaoRepository.usuarioDaSessaoAtiva(SESSAO, 30L, AGORA))
                .thenReturn(Optional.of(usuario(30, Papel.PACIENTE, 7L, null)));

        Jwt resultado = decodificador.decode(TOKEN);

        UsuarioLogado logado = TokenService.usuarioDe(resultado);
        assertThat(logado.papel()).isEqualTo(Papel.PACIENTE);
        assertThat(logado.pacienteId()).isEqualTo(7L);
        assertThat(logado.medicoId()).isNull();
        assertThat(resultado.getSubject()).isEqualTo("30");
        assertThat(resultado.getExpiresAt()).isEqualTo(AGORA.plusSeconds(840));
        assertThat(resultado.getTokenValue()).isEqualTo(TOKEN);
    }

    @Test
    void sessaoDeOutroUsuarioOuEncerradaERecusada() {
        when(assinatura.decode(TOKEN)).thenReturn(jwt("31", SESSAO.toString()).claim("papel", "ADMIN").build());
        when(sessaoRepository.usuarioDaSessaoAtiva(SESSAO, 31L, AGORA)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> decodificador.decode(TOKEN))
                .isInstanceOf(BadJwtException.class)
                .hasMessage("Sessão encerrada");
    }

    @Test
    void claimsMalformadasSaoRecusadasSemConsultarOBanco() {
        when(assinatura.decode(TOKEN)).thenReturn(jwt("nao-numero", SESSAO.toString()).build());
        assertThatThrownBy(() -> decodificador.decode(TOKEN)).isInstanceOf(BadJwtException.class);

        when(assinatura.decode(TOKEN)).thenReturn(jwt("30", "nao-uuid").build());
        assertThatThrownBy(() -> decodificador.decode(TOKEN)).isInstanceOf(BadJwtException.class);

        when(assinatura.decode(TOKEN)).thenReturn(Jwt.withTokenValue(TOKEN).header("alg", "HS256")
                .subject("30").build());
        assertThatThrownBy(() -> decodificador.decode(TOKEN)).isInstanceOf(BadJwtException.class);

        verifyNoInteractions(sessaoRepository);
    }

    @Test
    void assinaturaInvalidaNaoChegaAoBanco() {
        when(assinatura.decode(any())).thenThrow(new BadJwtException("assinatura inválida"));

        assertThatThrownBy(() -> decodificador.decode(TOKEN)).isInstanceOf(BadJwtException.class);
        verifyNoInteractions(sessaoRepository);
    }
}
