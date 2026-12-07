package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.exception.LoginBloqueadoException;
import com.exemplo.agendamento.repository.TentativaLoginRepository;
import com.exemplo.agendamento.security.LimiteDeTentativasDeLogin;
import com.exemplo.agendamento.security.LoginProperties;
import com.exemplo.agendamento.support.DadosFicticios;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Limite por IP e janela de contagem, com o repositório real. Os testes HTTP deixam o limite por IP desligado
 * (todo o MockMvc vem de 127.0.0.1), então ele é exercitado aqui direto no componente.
 */
class LimiteDeTentativasDeLoginIntegrationTest extends IntegracaoBase {

    private static final Duration JANELA = Duration.ofMinutes(15);
    private static final Duration BLOQUEIO = Duration.ofMinutes(10);

    @Autowired
    private TentativaLoginRepository repository;

    @Autowired
    private TransactionTemplate transacao;

    private final Instant agora = Instant.now().truncatedTo(ChronoUnit.MILLIS);

    private LimiteDeTentativasDeLogin limite(int porEmail, int porIp) {
        return new LimiteDeTentativasDeLogin(repository, new LoginProperties(porEmail, porIp, JANELA, BLOQUEIO));
    }

    private static String ip() {
        int n = DadosFicticios.proximo();
        return "203.0." + (n / 250 % 250) + "." + (n % 250);
    }

    private static String email() {
        return DadosFicticios.email("tentativa");
    }

    @Test
    void falhasDeEmailsDiferentesDoMesmoIpBloqueiamOIp() {
        LimiteDeTentativasDeLogin limite = limite(5, 3);
        String ip = ip();

        transacao.executeWithoutResult(t -> {
            for (int i = 0; i < 3; i++) {
                limite.registrarFalha(email(), ip, agora.plusSeconds(i));
            }
        });

        LoginBloqueadoException bloqueio = verificarBloqueado(limite, email(), ip, agora.plusSeconds(5));
        assertThat(bloqueio.getSegundosRestantes()).isBetween(1L, BLOQUEIO.toSeconds());
        // outro IP, mesmo instante: liberado
        assertThatCode(() -> verificar(limite, email(), ip(), agora.plusSeconds(5))).doesNotThrowAnyException();
        // terminado o bloqueio, o IP volta a poder tentar
        assertThatCode(() -> verificar(limite, email(), ip, agora.plus(BLOQUEIO).plusSeconds(3)))
                .doesNotThrowAnyException();
    }

    @Test
    void sucessoNaoZeraOContadorDoIp() {
        LimiteDeTentativasDeLogin limite = limite(5, 2);
        String ip = ip();
        String email = email();

        transacao.executeWithoutResult(t -> {
            limite.registrarFalha(email, ip, agora);
            limite.registrarSucesso(email);
            limite.registrarFalha(email, ip, agora.plusSeconds(1));
        });

        verificarBloqueado(limite, email(), ip, agora.plusSeconds(2));
    }

    @Test
    void falhasForaDaJanelaRecomecamAContagem() {
        LimiteDeTentativasDeLogin limite = limite(3, 0);
        String email = email();

        transacao.executeWithoutResult(t -> {
            limite.registrarFalha(email, null, agora);
            limite.registrarFalha(email, null, agora.plusSeconds(1));
            // a terceira falha chega depois da janela: conta como a primeira de uma nova janela
            limite.registrarFalha(email, null, agora.plus(JANELA).plusSeconds(1));
        });
        assertThatCode(() -> verificar(limite, email, null, agora.plus(JANELA).plusSeconds(2)))
                .doesNotThrowAnyException();

        transacao.executeWithoutResult(t -> {
            limite.registrarFalha(email, null, agora.plus(JANELA).plusSeconds(3));
            limite.registrarFalha(email, null, agora.plus(JANELA).plusSeconds(4));
        });
        verificarBloqueado(limite, email, null, agora.plus(JANELA).plusSeconds(5));
    }

    @Test
    void limiteZeradoNaoBloqueia() {
        LimiteDeTentativasDeLogin limite = limite(0, 0);
        String email = email();
        String ip = ip();

        transacao.executeWithoutResult(t -> {
            for (int i = 0; i < 20; i++) {
                limite.registrarFalha(email, ip, agora);
            }
        });

        assertThatCode(() -> verificar(limite, email, ip, agora)).doesNotThrowAnyException();
    }

    private void verificar(LimiteDeTentativasDeLogin limite, String email, String ip, Instant instante) {
        transacao.executeWithoutResult(t -> limite.verificar(email, ip, instante));
    }

    private LoginBloqueadoException verificarBloqueado(LimiteDeTentativasDeLogin limite, String email, String ip,
                                                       Instant instante) {
        AtomicReference<LoginBloqueadoException> capturada = new AtomicReference<>();
        assertThatThrownBy(() -> verificar(limite, email, ip, instante))
                .isInstanceOfSatisfying(LoginBloqueadoException.class, capturada::set);
        return capturada.get();
    }
}
