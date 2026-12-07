package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Especialidade;
import com.exemplo.agendamento.domain.Medico;
import com.exemplo.agendamento.dto.MedicoRequest;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.repository.MedicoRepository;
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
class MedicoServiceTest {

    @Mock
    private MedicoRepository repository;

    private MedicoService service;

    @BeforeEach
    void setUp() {
        service = new MedicoService(repository, Clock.fixed(Instant.parse("2030-01-01T00:00:00Z"), ZoneOffset.UTC));
    }

    @Test
    void cadastraMedico() {
        when(repository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        var resposta = service.cadastrar(new MedicoRequest("Dr. Fictício", "123456/SP",
                Especialidade.ORTOPEDIA, "Dr@Exemplo.com"));

        ArgumentCaptor<Medico> captor = ArgumentCaptor.forClass(Medico.class);
        verify(repository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getEmail()).isEqualTo("dr@exemplo.com");
        assertThat(resposta.especialidade()).isEqualTo(Especialidade.ORTOPEDIA);
    }

    @Test
    void rejeitaCrmDuplicado() {
        when(repository.existsByCrmIgnoreCase("123456/SP")).thenReturn(true);

        assertThatThrownBy(() -> service.cadastrar(new MedicoRequest("Dr. Fictício", "123456/SP",
                Especialidade.ORTOPEDIA, "dr@exemplo.com")))
                .isInstanceOf(ConflitoException.class)
                .hasMessageContaining("CRM");
        verify(repository, never()).saveAndFlush(any());
    }

    private static Medico medicoCadastrado() {
        return new Medico("Dr. Fictício", "123456/SP", Especialidade.ORTOPEDIA, "dr.ficticio@exemplo.com",
                Instant.EPOCH);
    }

    @Test
    void listarMascaraSoOEmail() {
        when(repository.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(medicoCadastrado())));

        var pagina = service.listar(PageRequest.of(0, 20));

        assertThat(pagina.getContent()).singleElement().satisfies(m -> {
            assertThat(m.email()).isEqualTo("d***@exemplo.com");
            assertThat(m.nome()).isEqualTo("Dr. Fictício");
            assertThat(m.crm()).isEqualTo("123456/SP");
            assertThat(m.especialidade()).isEqualTo(Especialidade.ORTOPEDIA);
        });
    }

    @Test
    void buscarDevolveEmailCompleto() {
        when(repository.findById(3L)).thenReturn(Optional.of(medicoCadastrado()));

        assertThat(service.buscar(3L).email()).isEqualTo("dr.ficticio@exemplo.com");
    }
}
