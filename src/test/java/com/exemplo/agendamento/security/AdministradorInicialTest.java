package com.exemplo.agendamento.security;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.Usuario;
import com.exemplo.agendamento.repository.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdministradorInicialTest {

    private static final Clock RELOGIO = Clock.fixed(Instant.parse("2030-03-04T12:00:00Z"), ZoneOffset.UTC);

    @Mock
    private UsuarioRepository usuarioRepository;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);

    private AdministradorInicial administrador(String email, String senha) {
        return new AdministradorInicial(usuarioRepository, passwordEncoder, RELOGIO, email, senha);
    }

    @Test
    void senhaDeExemploNaoCriaOAdministrador() {
        when(usuarioRepository.existsByPapel(Papel.ADMIN)).thenReturn(false);

        assertThatThrownBy(() -> administrador("admin@exemplo.com", "troque-esta-senha-1").run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("APP_ADMIN_SENHA ")
                .hasMessageNotContaining("troque-esta-senha-1");
        verify(usuarioRepository, never()).save(any());
    }

    @Test
    void senhaForteCriaOAdministradorComEmailNormalizado() {
        when(usuarioRepository.existsByPapel(Papel.ADMIN)).thenReturn(false);
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));

        administrador(" Admin@Exemplo.com ", "Rio7-Bonde-Azul").run(null);

        ArgumentCaptor<Usuario> salvo = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarioRepository).save(salvo.capture());
        assertThat(salvo.getValue().getEmail()).isEqualTo("admin@exemplo.com");
        assertThat(salvo.getValue().getPapel()).isEqualTo(Papel.ADMIN);
        assertThat(passwordEncoder.matches("Rio7-Bonde-Azul", salvo.getValue().getSenhaHash())).isTrue();
    }

    @Test
    void comAdministradorExistenteNaoValidaNemCria() {
        when(usuarioRepository.existsByPapel(Papel.ADMIN)).thenReturn(true);

        administrador("admin@exemplo.com", "fraca").run(null);

        verify(usuarioRepository, never()).save(any());
    }
}
