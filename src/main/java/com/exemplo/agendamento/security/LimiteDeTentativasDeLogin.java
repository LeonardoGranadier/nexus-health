package com.exemplo.agendamento.security;

import com.exemplo.agendamento.exception.LoginBloqueadoException;
import com.exemplo.agendamento.repository.TentativaLoginRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Bloqueio temporário de login por e-mail e por IP (ver {@link LoginProperties}). Verificado antes do BCrypt: uma
 * chave bloqueada não consome CPU com hash. E-mail e IP ficam no banco só como SHA-256.
 * <p>
 * As falhas contam também para e-mails sem conta, para o 429 não revelar quais e-mails existem.
 */
@Component
public class LimiteDeTentativasDeLogin {

    private static final Logger log = LoggerFactory.getLogger(LimiteDeTentativasDeLogin.class);

    private final TentativaLoginRepository repository;
    private final LoginProperties propriedades;

    public LimiteDeTentativasDeLogin(TentativaLoginRepository repository, LoginProperties propriedades) {
        this.repository = repository;
        this.propriedades = propriedades;
    }

    /** @throws LoginBloqueadoException se o e-mail ou o IP estiver bloqueado */
    @Transactional(propagation = Propagation.MANDATORY)
    public void verificar(String email, String ip, Instant agora) {
        repository.bloqueadoAte(chaves(email, ip), agora).ifPresent(fim -> {
            log.info("Login recusado por excesso de tentativas");
            throw new LoginBloqueadoException(Duration.between(agora, fim));
        });
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void registrarFalha(String email, String ip, Instant agora) {
        if (propriedades.maxFalhasPorEmail() > 0) {
            repository.registrarFalha(chaveDoEmail(email), propriedades.maxFalhasPorEmail(), propriedades.janela(),
                    propriedades.bloqueio(), agora);
        }
        if (ip != null && propriedades.maxFalhasPorIp() > 0) {
            repository.registrarFalha(chaveDoIp(ip), propriedades.maxFalhasPorIp(), propriedades.janela(),
                    propriedades.bloqueio(), agora);
        }
    }

    /** Login bem-sucedido zera o contador do e-mail (o do IP segue: o IP pode ser compartilhado por um atacante). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void registrarSucesso(String email) {
        repository.limpar(chaveDoEmail(email));
    }

    private List<String> chaves(String email, String ip) {
        List<String> chaves = new ArrayList<>(2);
        if (propriedades.maxFalhasPorEmail() > 0) {
            chaves.add(chaveDoEmail(email));
        }
        if (ip != null && propriedades.maxFalhasPorIp() > 0) {
            chaves.add(chaveDoIp(ip));
        }
        return chaves;
    }

    static String chaveDoEmail(String email) {
        return "email:" + TokenService.hash(email);
    }

    static String chaveDoIp(String ip) {
        return "ip:" + TokenService.hash(ip);
    }
}
