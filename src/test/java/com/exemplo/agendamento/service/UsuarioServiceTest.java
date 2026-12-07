package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.Usuario;
import com.exemplo.agendamento.dto.UsuarioRequest;
import com.exemplo.agendamento.dto.UsuarioResponse;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.MedicoRepository;
import com.exemplo.agendamento.repository.PacienteRepository;
import com.exemplo.agendamento.repository.SessaoRepository;
import com.exemplo.agendamento.repository.UsuarioRepository;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UsuarioServiceTest {

    private static final Instant AGORA = Instant.parse("2030-01-10T12:00:00Z");
    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final String SENHA = "Senha-ficticia-123";
    private static final UsuarioLogado ADMIN = new UsuarioLogado(1L, Papel.ADMIN, null, null, UUID.randomUUID());

    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private SessaoRepository sessaoRepository;
    @Mock
    private PacienteRepository pacienteRepository;
    @Mock
    private MedicoRepository medicoRepository;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private UsuarioService service;

    @BeforeEach
    void setUp() {
        service = new UsuarioService(usuarioRepository, sessaoRepository, pacienteRepository, medicoRepository,
                passwordEncoder, Clock.fixed(AGORA, ZoneOffset.UTC), ZONA);
    }

    private static Usuario usuarioExistente(Long id, String email) {
        Usuario usuario = new Usuario(email, "$2a$04$hashficticio", Papel.RECEPCAO, null, null, AGORA);
        ReflectionTestUtils.setField(usuario, "id", id);
        return usuario;
    }

    @Test
    void pacienteSemPacienteIdViolaVinculo() {
        assertThatThrownBy(() -> service.criar(new UsuarioRequest("p@exemplo.com", SENHA, Papel.PACIENTE, null, null)))
                .isInstanceOf(RegraDeNegocioException.class);
        verifyNoInteractions(usuarioRepository, pacienteRepository, medicoRepository);
    }

    @Test
    void adminComMedicoIdViolaVinculo() {
        assertThatThrownBy(() -> service.criar(new UsuarioRequest("a@exemplo.com", SENHA, Papel.ADMIN, null, 2L)))
                .isInstanceOf(RegraDeNegocioException.class);
        verifyNoInteractions(usuarioRepository, pacienteRepository, medicoRepository);
    }

    @Test
    void medicoComPacienteIdViolaVinculo() {
        assertThatThrownBy(() -> service.criar(new UsuarioRequest("m@exemplo.com", SENHA, Papel.MEDICO, 1L, 2L)))
                .isInstanceOf(RegraDeNegocioException.class);
        verifyNoInteractions(usuarioRepository);
    }

    @Test
    void pacienteVinculadoACadastroInexistenteResponde404() {
        when(pacienteRepository.existsById(7L)).thenReturn(false);

        assertThatThrownBy(() -> service.criar(new UsuarioRequest("p@exemplo.com", SENHA, Papel.PACIENTE, 7L, null)))
                .isInstanceOf(RecursoNaoEncontradoException.class);
        verify(usuarioRepository, never()).saveAndFlush(any());
    }

    @Test
    void emailDuplicadoGeraConflito() {
        when(usuarioRepository.existsByEmail("recepcao@exemplo.com")).thenReturn(true);

        assertThatThrownBy(() -> service.criar(
                new UsuarioRequest(" Recepcao@Exemplo.COM ", SENHA, Papel.RECEPCAO, null, null)))
                .isInstanceOf(ConflitoException.class)
                .hasMessageContaining("e-mail");
        verify(usuarioRepository, never()).saveAndFlush(any());
    }

    @Test
    void pacienteQueJaTemUsuarioGeraConflito() {
        when(pacienteRepository.existsById(1L)).thenReturn(true);
        when(usuarioRepository.existsByPacienteId(1L)).thenReturn(true);

        assertThatThrownBy(() -> service.criar(new UsuarioRequest("p@exemplo.com", SENHA, Papel.PACIENTE, 1L, null)))
                .isInstanceOf(ConflitoException.class);
        verify(usuarioRepository, never()).saveAndFlush(any());
    }

    @Test
    void gravaSomenteOHashBCryptDaSenha() {
        when(pacienteRepository.existsById(1L)).thenReturn(true);
        when(usuarioRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        UsuarioResponse resposta = service.criar(
                new UsuarioRequest(" Maria@Exemplo.COM ", SENHA, Papel.PACIENTE, 1L, null));

        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarioRepository).saveAndFlush(captor.capture());
        Usuario salvo = captor.getValue();
        assertThat(salvo.getSenhaHash()).isNotEqualTo(SENHA).doesNotContain(SENHA).startsWith("$2");
        assertThat(passwordEncoder.matches(SENHA, salvo.getSenhaHash())).isTrue();
        assertThat(salvo.getEmail()).isEqualTo("maria@exemplo.com");
        assertThat(salvo.isAtivo()).isTrue();
        assertThat(resposta.papel()).isEqualTo(Papel.PACIENTE);
        assertThat(resposta.pacienteId()).isEqualTo(1L);
    }

    @Test
    void naoPermiteDesativarOProprioUsuario() {
        assertThatThrownBy(() -> service.desativar(1L, ADMIN))
                .isInstanceOf(RegraDeNegocioException.class);
        verifyNoInteractions(usuarioRepository, sessaoRepository);
    }

    @Test
    void desativarRevogaTodasAsSessoes() {
        Usuario usuario = usuarioExistente(5L, "recepcao@exemplo.com");
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(usuario));

        UsuarioResponse resposta = service.desativar(5L, ADMIN);

        assertThat(usuario.isAtivo()).isFalse();
        assertThat(resposta.ativo()).isFalse();
        verify(sessaoRepository).revogarTodasDoUsuario(5L, AGORA);
    }

    @Test
    void desativarUsuarioInexistenteResponde404() {
        when(usuarioRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.desativar(99L, ADMIN))
                .isInstanceOf(RecursoNaoEncontradoException.class);
        verifyNoInteractions(sessaoRepository);
    }

    @Test
    void reativarVoltaAAtivar() {
        Usuario usuario = usuarioExistente(5L, "recepcao@exemplo.com");
        usuario.desativar();
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(usuario));

        assertThat(service.reativar(5L).ativo()).isTrue();
    }

    @Test
    void listarMascaraOEmail() {
        when(usuarioRepository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(usuarioExistente(5L, "maria.souza@exemplo.com"))));

        var pagina = service.listar(PageRequest.of(0, 20));

        assertThat(pagina.getContent()).singleElement()
                .extracting(UsuarioResponse::email)
                .isEqualTo("m***@exemplo.com");
    }

    @Test
    void buscarDevolveEmailCompleto() {
        when(usuarioRepository.findById(5L)).thenReturn(Optional.of(usuarioExistente(5L, "maria.souza@exemplo.com")));

        assertThat(service.buscar(5L).email()).isEqualTo("maria.souza@exemplo.com");
    }
}
