package com.exemplo.agendamento.security;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.Usuario;
import com.exemplo.agendamento.repository.UsuarioRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * Cria o primeiro ADMIN na subida, a partir de {@code APP_ADMIN_EMAIL} e {@code APP_ADMIN_SENHA}, se ainda não houver
 * nenhum. Sem as variáveis, nada é criado. A senha precisa cumprir a {@link PoliticaDeSenha} e nunca fica no código
 * nem nos logs; o e-mail também não vai para o log.
 */
@Component
public class AdministradorInicial implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdministradorInicial.class);

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final String email;
    private final String senha;

    public AdministradorInicial(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder, Clock clock,
                                @Value("${app.seguranca.admin-inicial.email:}") String email,
                                @Value("${app.seguranca.admin-inicial.senha:}") String senha) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.email = email;
        this.senha = senha;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (usuarioRepository.existsByPapel(Papel.ADMIN)) {
            return;
        }
        if (email.isBlank() || senha.isBlank()) {
            log.warn("Nenhum ADMIN cadastrado. Defina APP_ADMIN_EMAIL e APP_ADMIN_SENHA para criar o primeiro.");
            return;
        }
        PoliticaDeSenha.violacao(senha, email).ifPresent(motivo -> {
            throw new IllegalStateException("APP_ADMIN_SENHA " + motivo);
        });
        String emailNormalizado = email.trim().toLowerCase(Locale.ROOT);
        Usuario admin = usuarioRepository.save(new Usuario(emailNormalizado, passwordEncoder.encode(senha),
                Papel.ADMIN, null, null, clock.instant().truncatedTo(ChronoUnit.MICROS)));
        log.info("Administrador inicial criado (usuário {})", admin.getId());
    }
}
