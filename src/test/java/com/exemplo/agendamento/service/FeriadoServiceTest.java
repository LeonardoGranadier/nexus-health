package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Feriado;
import com.exemplo.agendamento.dto.FeriadoRequest;
import com.exemplo.agendamento.dto.FeriadoResponse;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.ConsultaRepository;
import com.exemplo.agendamento.repository.FeriadoRepository;
import com.exemplo.agendamento.repository.TravaDosFeriados;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FeriadoServiceTest {

    /** 10/01/2030 09:00 em São Paulo. */
    private static final Instant AGORA = Instant.parse("2030-01-10T12:00:00Z");
    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final LocalDate NATAL = LocalDate.of(2030, 12, 25);

    @Mock
    private FeriadoRepository feriadoRepository;
    @Mock
    private ConsultaRepository consultaRepository;
    @Mock
    private TravaDosFeriados trava;

    private FeriadoService service;

    @BeforeEach
    void setUp() {
        service = servicoCom(Clock.fixed(AGORA, ZoneOffset.UTC));
    }

    private FeriadoService servicoCom(Clock relogio) {
        return new FeriadoService(feriadoRepository, consultaRepository, trava, relogio, ZONA);
    }

    private void salvarDevolveComId() {
        when(feriadoRepository.saveAndFlush(any(Feriado.class))).thenAnswer(inv -> {
            Feriado f = inv.getArgument(0);
            ReflectionTestUtils.setField(f, "id", 70L);
            return f;
        });
    }

    @Test
    void cadastraERetornaConsultasAfetadasDoDiaInteiroNoFuso() {
        when(feriadoRepository.existsByData(NATAL)).thenReturn(false);
        salvarDevolveComId();
        Instant inicioDoDia = Instant.parse("2030-12-25T03:00:00Z");
        Instant fimDoDia = Instant.parse("2030-12-26T03:00:00Z");
        when(consultaRepository.findIdsAgendadasComAgendaConfigurada(inicioDoDia, fimDoDia))
                .thenReturn(List.of(7L, 8L));

        FeriadoResponse resposta = service.cadastrar(new FeriadoRequest(NATAL, "  Natal  "));

        assertThat(resposta.id()).isEqualTo(70L);
        assertThat(resposta.data()).isEqualTo(NATAL);
        assertThat(resposta.descricao()).isEqualTo("Natal");
        assertThat(resposta.consultasAfetadas()).containsExactly(7L, 8L);
        ArgumentCaptor<Feriado> captor = ArgumentCaptor.forClass(Feriado.class);
        verify(feriadoRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getCriadoEm()).isEqualTo(AGORA);
    }

    @Test
    void cadastroSemConsultasAfetadasRetornaListaVazia() {
        when(feriadoRepository.existsByData(NATAL)).thenReturn(false);
        salvarDevolveComId();
        when(consultaRepository.findIdsAgendadasComAgendaConfigurada(any(), any())).thenReturn(List.of());

        assertThat(service.cadastrar(new FeriadoRequest(NATAL, "Natal")).consultasAfetadas()).isEmpty();
    }

    @Test
    void pegaATravaExclusivaAntesDeVerificarDuplicidadeESalvar() {
        when(feriadoRepository.existsByData(NATAL)).thenReturn(false);
        salvarDevolveComId();
        when(consultaRepository.findIdsAgendadasComAgendaConfigurada(any(), any())).thenReturn(List.of());

        service.cadastrar(new FeriadoRequest(NATAL, "Natal"));

        InOrder ordem = inOrder(trava, feriadoRepository, consultaRepository);
        ordem.verify(trava).exclusiva();
        ordem.verify(feriadoRepository).existsByData(NATAL);
        ordem.verify(feriadoRepository).saveAndFlush(any(Feriado.class));
        ordem.verify(consultaRepository).findIdsAgendadasComAgendaConfigurada(any(), any());
        verify(trava, never()).compartilhada();
    }

    @Test
    void dataPassadaRetorna422SemPegarTrava() {
        assertThatThrownBy(() -> service.cadastrar(new FeriadoRequest(LocalDate.of(2030, 1, 9), "Feriado fictício")))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("Não é permitido cadastrar feriado em data passada");

        verifyNoInteractions(trava, feriadoRepository, consultaRepository);
    }

    @Test
    void hojeNoFusoDaAplicacaoNaoEhPassadoMesmoQueEmUtcJaSejaAmanha() {
        // 11/01 01:00 UTC = 10/01 22:00 em São Paulo
        FeriadoService tarde = servicoCom(Clock.fixed(Instant.parse("2030-01-11T01:00:00Z"), ZoneOffset.UTC));
        LocalDate hoje = LocalDate.of(2030, 1, 10);
        when(feriadoRepository.existsByData(hoje)).thenReturn(false);
        salvarDevolveComId();
        when(consultaRepository.findIdsAgendadasComAgendaConfigurada(Instant.parse("2030-01-10T03:00:00Z"),
                Instant.parse("2030-01-11T03:00:00Z"))).thenReturn(List.of(3L));

        FeriadoResponse resposta = tarde.cadastrar(new FeriadoRequest(hoje, "Ponto facultativo fictício"));

        assertThat(resposta.consultasAfetadas()).containsExactly(3L);
    }

    @Test
    void dataDuplicadaRetornaConflitoSemSalvar() {
        when(feriadoRepository.existsByData(NATAL)).thenReturn(true);

        assertThatThrownBy(() -> service.cadastrar(new FeriadoRequest(NATAL, "Natal")))
                .isInstanceOf(ConflitoException.class)
                .hasMessage("Já existe feriado cadastrado nessa data");

        verify(trava).exclusiva();
        verify(feriadoRepository, never()).saveAndFlush(any());
        verifyNoInteractions(consultaRepository);
    }

    @Test
    void listarSemDatasUsaDeHojeAteUmAnoESemConsultasAfetadas() {
        Feriado feriado = new Feriado(NATAL, "Natal", AGORA);
        ReflectionTestUtils.setField(feriado, "id", 70L);
        when(feriadoRepository.findByDataBetweenOrderByData(LocalDate.of(2030, 1, 10), LocalDate.of(2031, 1, 10)))
                .thenReturn(List.of(feriado));

        List<FeriadoResponse> lista = service.listar(null, null);

        assertThat(lista).containsExactly(new FeriadoResponse(70L, NATAL, "Natal", null));
    }

    @Test
    void listarComAteAnteriorADeRetorna422() {
        assertThatThrownBy(() -> service.listar(LocalDate.of(2030, 2, 1), LocalDate.of(2030, 1, 1)))
                .isInstanceOf(RegraDeNegocioException.class);
        verifyNoInteractions(feriadoRepository);
    }

    @Test
    void removerApagaOFeriado() {
        Feriado feriado = new Feriado(NATAL, "Natal", AGORA);
        when(feriadoRepository.findById(70L)).thenReturn(Optional.of(feriado));

        service.remover(70L);

        verify(feriadoRepository).delete(feriado);
        verify(feriadoRepository).flush();
    }

    @Test
    void removerInexistenteRetorna404() {
        when(feriadoRepository.findById(70L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.remover(70L)).isInstanceOf(RecursoNaoEncontradoException.class);
        verify(feriadoRepository, never()).delete(any());
    }
}
