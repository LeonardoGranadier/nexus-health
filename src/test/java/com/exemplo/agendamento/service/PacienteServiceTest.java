package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Paciente;
import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.MotivoAcesso;
import com.exemplo.agendamento.domain.OperacaoAuditoria;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.dto.PacienteRequest;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.repository.PacienteRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PacienteServiceTest {

    @Mock
    private PacienteRepository repository;
    @Mock
    private AuditoriaPacienteService auditoria;
    private static final UsuarioLogado ADMIN = new UsuarioLogado(1L, Papel.ADMIN, null, null, null);
    private static final UsuarioLogado PACIENTE = new UsuarioLogado(2L, Papel.PACIENTE, 7L, null, null);

    private PacienteService service;

    private final PacienteRequest request = new PacienteRequest(" Maria Fictícia ", "52998224725",
            " Maria@Exemplo.COM ", "11987654321", LocalDate.of(1990, 5, 20));

    @BeforeEach
    void setUp() {
        service = new PacienteService(repository, Clock.fixed(Instant.parse("2030-01-01T00:00:00Z"), ZoneOffset.UTC),
                auditoria);
    }

    @Test
    void cadastraNormalizandoNomeEEmail() {
        when(repository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        service.cadastrar(request, ADMIN);

        ArgumentCaptor<Paciente> captor = ArgumentCaptor.forClass(Paciente.class);
        verify(repository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getNome()).isEqualTo("Maria Fictícia");
        assertThat(captor.getValue().getEmail()).isEqualTo("maria@exemplo.com");
    }

    @Test
    void rejeitaCpfDuplicado() {
        when(repository.existsByCpf("52998224725")).thenReturn(true);

        assertThatThrownBy(() -> service.cadastrar(request, ADMIN))
                .isInstanceOf(ConflitoException.class)
                .hasMessageContaining("CPF");
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void rejeitaEmailDuplicado() {
        when(repository.existsByEmailIgnoreCase("maria@exemplo.com")).thenReturn(true);

        assertThatThrownBy(() -> service.cadastrar(request, ADMIN))
                .isInstanceOf(ConflitoException.class)
                .hasMessageContaining("e-mail");
    }

    @Test
    void buscarInexistenteLanca404() {
        when(repository.findById(7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.buscar(7L, ADMIN)).isInstanceOf(RecursoNaoEncontradoException.class);
    }

    private static Paciente pacienteCadastrado() {
        return new Paciente("Maria Fictícia", "12345678909", "maria.souza@exemplo.com", "(11) 98765-4321",
                LocalDate.of(1990, 5, 20), Instant.EPOCH);
    }

    @Test
    void listarMascaraCpfEmailETelefone() {
        when(repository.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(pacienteCadastrado())));

        var pagina = service.listar(PageRequest.of(0, 20), ADMIN);

        assertThat(pagina.getContent()).singleElement().satisfies(p -> {
            assertThat(p.nome()).isEqualTo("Maria Fictícia");
            assertThat(p.cpf()).isEqualTo("***.456.789-**");
            assertThat(p.email()).isEqualTo("m***@exemplo.com");
            assertThat(p.telefone()).isEqualTo("*******4321");
            assertThat(p.dataNascimento()).isEqualTo(LocalDate.of(1990, 5, 20));
        });
    }

    @Test
    void buscarDevolveDadosCompletos() {
        when(repository.findById(7L)).thenReturn(Optional.of(pacienteCadastrado()));

        var resposta = service.buscar(7L, PACIENTE);

        assertThat(resposta.cpf()).isEqualTo("12345678909");
        assertThat(resposta.email()).isEqualTo("maria.souza@exemplo.com");
        assertThat(resposta.telefone()).isEqualTo("(11) 98765-4321");
        verify(auditoria).registrar(7L, PACIENTE, OperacaoAuditoria.LEITURA_COMPLETA, null);
    }

    @Test
    void equipeVeDadosMascaradosPorPadrao() {
        when(repository.findById(7L)).thenReturn(Optional.of(pacienteCadastrado()));
        assertThat(service.buscar(7L, ADMIN).cpf()).isEqualTo("***.456.789-**");
        verify(auditoria).registrar(7L, ADMIN, OperacaoAuditoria.LEITURA, null);
    }

    @Test
    void equipeVeDadosCompletosComJustificativa() {
        when(repository.findById(7L)).thenReturn(Optional.of(pacienteCadastrado()));
        assertThat(service.dadosCompletos(7L, MotivoAcesso.CONFERENCIA_CADASTRAL, ADMIN).cpf())
                .isEqualTo("12345678909");
        verify(auditoria).registrar(7L, ADMIN, OperacaoAuditoria.LEITURA_COMPLETA,
                MotivoAcesso.CONFERENCIA_CADASTRAL);
    }
}
