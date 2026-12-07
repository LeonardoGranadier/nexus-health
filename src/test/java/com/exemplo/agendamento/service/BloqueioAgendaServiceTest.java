package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.BloqueioAgenda;
import com.exemplo.agendamento.domain.Especialidade;
import com.exemplo.agendamento.domain.IntervaloOcupado;
import com.exemplo.agendamento.domain.Medico;
import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.Responsavel;
import com.exemplo.agendamento.domain.TipoBloqueio;
import com.exemplo.agendamento.dto.BloqueioRequest;
import com.exemplo.agendamento.dto.BloqueioResponse;
import com.exemplo.agendamento.dto.FeriasRequest;
import com.exemplo.agendamento.dto.ResponsavelResponse;
import com.exemplo.agendamento.exception.ConsultasAfetadasException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.BloqueioAgendaRepository;
import com.exemplo.agendamento.repository.ConsultaRepository;
import com.exemplo.agendamento.repository.MedicoRepository;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BloqueioAgendaServiceTest {

    private static final Instant AGORA = Instant.parse("2030-01-10T12:00:00Z");
    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final OffsetDateTime INICIO = OffsetDateTime.parse("2030-01-15T14:00:00-03:00");
    private static final OffsetDateTime FIM = OffsetDateTime.parse("2030-01-15T18:00:00-03:00");
    private static final UsuarioLogado RECEPCAO =
            new UsuarioLogado(100L, Papel.RECEPCAO, null, null, UUID.randomUUID());
    private static final UsuarioLogado PROPRIO_MEDICO =
            new UsuarioLogado(301L, Papel.MEDICO, null, 2L, UUID.randomUUID());
    private static final UsuarioLogado OUTRO_MEDICO =
            new UsuarioLogado(302L, Papel.MEDICO, null, 9L, UUID.randomUUID());
    private static final UsuarioLogado PACIENTE =
            new UsuarioLogado(201L, Papel.PACIENTE, 1L, null, UUID.randomUUID());

    @Mock
    private BloqueioAgendaRepository bloqueioRepository;
    @Mock
    private MedicoRepository medicoRepository;
    @Mock
    private ConsultaRepository consultaRepository;

    private BloqueioAgendaService service;
    private Medico medico;

    @BeforeEach
    void setUp() {
        service = new BloqueioAgendaService(bloqueioRepository, medicoRepository, consultaRepository,
                Clock.fixed(AGORA, ZoneOffset.UTC), ZONA);
        medico = new Medico("Médico Fictício", "1234/SP", Especialidade.CLINICA_GERAL, "m@exemplo.com", AGORA);
        ReflectionTestUtils.setField(medico, "id", 2L);
    }

    private void medicoExiste() {
        when(medicoRepository.findByIdParaAtualizacao(2L)).thenReturn(Optional.of(medico));
    }

    private void salvarDevolveOProprio() {
        when(bloqueioRepository.saveAndFlush(any(BloqueioAgenda.class))).thenAnswer(inv -> {
            BloqueioAgenda b = inv.getArgument(0);
            ReflectionTestUtils.setField(b, "id", 50L);
            return b;
        });
    }

    // ---------- bloquear ----------

    @Test
    void recepcaoBloqueiaPeriodoSemConsultas() {
        medicoExiste();
        when(consultaRepository.findAgendadasDoMedico(2L, INICIO.toInstant(), FIM.toInstant())).thenReturn(List.of());
        salvarDevolveOProprio();

        BloqueioResponse resposta = service.bloquear(2L, new BloqueioRequest(INICIO, FIM, "  Congresso médico  "),
                RECEPCAO);

        assertThat(resposta.id()).isEqualTo(50L);
        assertThat(resposta.medicoId()).isEqualTo(2L);
        assertThat(resposta.tipo()).isEqualTo(TipoBloqueio.BLOQUEIO);
        assertThat(resposta.inicio()).isEqualTo(INICIO);
        assertThat(resposta.fim()).isEqualTo(FIM);
        assertThat(resposta.motivo()).isEqualTo("Congresso médico");
        assertThat(resposta.criadoEm().toInstant()).isEqualTo(AGORA);
        assertThat(resposta.criadoPor()).isEqualTo(new ResponsavelResponse(100L, Papel.RECEPCAO));
    }

    @Test
    void travaOMedicoAntesDeVerificarConflitosEDeSalvar() {
        medicoExiste();
        when(consultaRepository.findAgendadasDoMedico(2L, INICIO.toInstant(), FIM.toInstant())).thenReturn(List.of());
        salvarDevolveOProprio();

        service.bloquear(2L, new BloqueioRequest(INICIO, FIM, null), RECEPCAO);

        InOrder ordem = inOrder(medicoRepository, consultaRepository, bloqueioRepository);
        ordem.verify(medicoRepository).findByIdParaAtualizacao(2L);
        ordem.verify(consultaRepository).findAgendadasDoMedico(2L, INICIO.toInstant(), FIM.toInstant());
        ordem.verify(bloqueioRepository).saveAndFlush(any(BloqueioAgenda.class));
    }

    @Test
    void motivoEmBrancoViraNulo() {
        medicoExiste();
        when(consultaRepository.findAgendadasDoMedico(2L, INICIO.toInstant(), FIM.toInstant())).thenReturn(List.of());
        salvarDevolveOProprio();

        BloqueioResponse resposta = service.bloquear(2L, new BloqueioRequest(INICIO, FIM, "   "), RECEPCAO);

        assertThat(resposta.motivo()).isNull();
    }

    @Test
    void proprioMedicoBloqueiaASuaAgendaERegistraOResponsavel() {
        medicoExiste();
        when(consultaRepository.findAgendadasDoMedico(2L, INICIO.toInstant(), FIM.toInstant())).thenReturn(List.of());
        salvarDevolveOProprio();

        service.bloquear(2L, new BloqueioRequest(INICIO, FIM, null), PROPRIO_MEDICO);

        ArgumentCaptor<BloqueioAgenda> captor = ArgumentCaptor.forClass(BloqueioAgenda.class);
        verify(bloqueioRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getCriadoPorId()).isEqualTo(301L);
        assertThat(captor.getValue().getCriadoPorPapel()).isEqualTo(Papel.MEDICO);
    }

    @Test
    void pacienteNaoGerenciaAgendaENadaEhConsultado() {
        assertThatThrownBy(() -> service.bloquear(2L, new BloqueioRequest(INICIO, FIM, null), PACIENTE))
                .isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(medicoRepository, consultaRepository, bloqueioRepository);
    }

    @Test
    void outroMedicoNaoGerenciaAgendaAlheia() {
        assertThatThrownBy(() -> service.bloquear(2L, new BloqueioRequest(INICIO, FIM, null), OUTRO_MEDICO))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.registrarFerias(2L,
                new FeriasRequest(LocalDate.of(2030, 7, 1), LocalDate.of(2030, 7, 15), null), OUTRO_MEDICO))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.remover(2L, 50L, OUTRO_MEDICO))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.listar(2L, null, null, OUTRO_MEDICO))
                .isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(medicoRepository, consultaRepository, bloqueioRepository);
    }

    @Test
    void medicoInexistenteRetorna404() {
        when(medicoRepository.findByIdParaAtualizacao(2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.bloquear(2L, new BloqueioRequest(INICIO, FIM, null), RECEPCAO))
                .isInstanceOf(RecursoNaoEncontradoException.class);

        verifyNoInteractions(consultaRepository, bloqueioRepository);
    }

    @Test
    void periodoQueCruzaConsultasAgendadasEhRecusadoComOsIdsENadaEhSalvo() {
        medicoExiste();
        when(consultaRepository.findAgendadasDoMedico(2L, INICIO.toInstant(), FIM.toInstant())).thenReturn(List.of(
                new IntervaloOcupado(7L, INICIO.toInstant(), INICIO.plusMinutes(30).toInstant()),
                new IntervaloOcupado(8L, INICIO.plusHours(1).toInstant(), INICIO.plusMinutes(90).toInstant())));

        assertThatThrownBy(() -> service.bloquear(2L, new BloqueioRequest(INICIO, FIM, null), RECEPCAO))
                .isInstanceOfSatisfying(ConsultasAfetadasException.class,
                        e -> assertThat(e.getConsultas()).containsExactly(7L, 8L))
                .hasMessageContaining("remarque ou cancele");

        verify(bloqueioRepository, never()).saveAndFlush(any());
    }

    @Test
    void bloqueioQueJaComecouSoVerificaConsultasDaquiParaFrente() {
        // consultas antigas do mesmo dia não impedem bloquear o resto do período
        Instant inicio = AGORA.minusSeconds(3600);
        Instant fim = AGORA.plusSeconds(7200);
        medicoExiste();
        when(consultaRepository.findAgendadasDoMedico(2L, AGORA, fim)).thenReturn(List.of());
        salvarDevolveOProprio();

        BloqueioResponse resposta = service.bloquear(2L, new BloqueioRequest(inicio.atZone(ZONA).toOffsetDateTime(),
                fim.atZone(ZONA).toOffsetDateTime(), null), RECEPCAO);

        assertThat(resposta.inicio().toInstant()).isEqualTo(inicio);
        verify(consultaRepository).findAgendadasDoMedico(2L, AGORA, fim);
    }

    @Test
    void fimAntesDoInicioRetorna422SemSalvar() {
        medicoExiste();

        assertThatThrownBy(() -> service.bloquear(2L, new BloqueioRequest(FIM, INICIO, null), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("O fim do período deve ser posterior ao início");

        verifyNoInteractions(consultaRepository, bloqueioRepository);
    }

    // ---------- férias ----------

    @Test
    void feriasViramDiasInteirosNoFusoDaAplicacao() {
        Instant inicio = Instant.parse("2030-07-01T03:00:00Z"); // 01/07 00:00 em São Paulo
        Instant fim = Instant.parse("2030-07-16T03:00:00Z"); // fim do dia 15/07 (exclusivo)
        medicoExiste();
        when(consultaRepository.findAgendadasDoMedico(2L, inicio, fim)).thenReturn(List.of());
        salvarDevolveOProprio();

        BloqueioResponse resposta = service.registrarFerias(2L,
                new FeriasRequest(LocalDate.of(2030, 7, 1), LocalDate.of(2030, 7, 15), "Férias de julho"), RECEPCAO);

        assertThat(resposta.tipo()).isEqualTo(TipoBloqueio.FERIAS);
        assertThat(resposta.inicio()).isEqualTo(OffsetDateTime.parse("2030-07-01T00:00:00-03:00"));
        assertThat(resposta.fim()).isEqualTo(OffsetDateTime.parse("2030-07-16T00:00:00-03:00"));
        assertThat(resposta.motivo()).isEqualTo("Férias de julho");
        ArgumentCaptor<BloqueioAgenda> captor = ArgumentCaptor.forClass(BloqueioAgenda.class);
        verify(bloqueioRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getInicio()).isEqualTo(inicio);
        assertThat(captor.getValue().getFim()).isEqualTo(fim);
    }

    @Test
    void feriasDeUmDiaSoOcupamODiaInteiro() {
        Instant inicio = Instant.parse("2030-07-01T03:00:00Z");
        Instant fim = Instant.parse("2030-07-02T03:00:00Z");
        medicoExiste();
        when(consultaRepository.findAgendadasDoMedico(2L, inicio, fim)).thenReturn(List.of());
        salvarDevolveOProprio();

        BloqueioResponse resposta = service.registrarFerias(2L,
                new FeriasRequest(LocalDate.of(2030, 7, 1), LocalDate.of(2030, 7, 1), null), PROPRIO_MEDICO);

        assertThat(resposta.inicio().toInstant()).isEqualTo(inicio);
        assertThat(resposta.fim().toInstant()).isEqualTo(fim);
    }

    @Test
    void feriasComConsultasAgendadasSaoRecusadas() {
        Instant inicio = Instant.parse("2030-07-01T03:00:00Z");
        Instant fim = Instant.parse("2030-07-16T03:00:00Z");
        medicoExiste();
        when(consultaRepository.findAgendadasDoMedico(2L, inicio, fim)).thenReturn(List.of(
                new IntervaloOcupado(12L, Instant.parse("2030-07-03T13:00:00Z"), Instant.parse("2030-07-03T13:30:00Z"))));

        assertThatThrownBy(() -> service.registrarFerias(2L,
                new FeriasRequest(LocalDate.of(2030, 7, 1), LocalDate.of(2030, 7, 15), null), RECEPCAO))
                .isInstanceOfSatisfying(ConsultasAfetadasException.class,
                        e -> assertThat(e.getConsultas()).containsExactly(12L));

        verify(bloqueioRepository, never()).saveAndFlush(any());
    }

    @Test
    void ultimoDiaDeFeriasAnteriorAoPrimeiroRetorna422() {
        assertThatThrownBy(() -> service.registrarFerias(2L,
                new FeriasRequest(LocalDate.of(2030, 7, 15), LocalDate.of(2030, 7, 1), null), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("O último dia de férias não pode ser anterior ao primeiro");

        verifyNoInteractions(medicoRepository, consultaRepository, bloqueioRepository);
    }

    @Test
    void feriasDeMaisDe366DiasSaoRecusadas() {
        medicoExiste();

        assertThatThrownBy(() -> service.registrarFerias(2L,
                new FeriasRequest(LocalDate.of(2030, 7, 1), LocalDate.of(2031, 7, 2), null), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("O período pode ter no máximo 366 dias");

        verifyNoInteractions(consultaRepository, bloqueioRepository);
    }

    // ---------- listar e remover ----------

    @Test
    void listarSemDatasUsaDeHojeAteUmAnoNoFuso() {
        when(medicoRepository.existsById(2L)).thenReturn(true);
        BloqueioAgenda existente = BloqueioAgenda.criar(2L, TipoBloqueio.BLOQUEIO, INICIO.toInstant(), FIM.toInstant(),
                null, new Responsavel(100L, Papel.RECEPCAO), AGORA);
        when(bloqueioRepository.findQueCruzam(2L, Instant.parse("2030-01-10T03:00:00Z"),
                Instant.parse("2031-01-11T03:00:00Z"))).thenReturn(List.of(existente));

        List<BloqueioResponse> lista = service.listar(2L, null, null, PROPRIO_MEDICO);

        assertThat(lista).hasSize(1);
        assertThat(lista.getFirst().inicio()).isEqualTo(INICIO);
    }

    @Test
    void listarComAteAnteriorADeRetorna422() {
        when(medicoRepository.existsById(2L)).thenReturn(true);

        assertThatThrownBy(() -> service.listar(2L, LocalDate.of(2030, 2, 1), LocalDate.of(2030, 1, 1), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class);
        verifyNoInteractions(bloqueioRepository);
    }

    @Test
    void listarDeMedicoInexistenteRetorna404() {
        when(medicoRepository.existsById(2L)).thenReturn(false);

        assertThatThrownBy(() -> service.listar(2L, null, null, RECEPCAO))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    @Test
    void removerTravaOMedicoEApagaOBloqueio() {
        medicoExiste();
        BloqueioAgenda existente = BloqueioAgenda.criar(2L, TipoBloqueio.BLOQUEIO, INICIO.toInstant(), FIM.toInstant(),
                null, new Responsavel(100L, Papel.RECEPCAO), AGORA);
        when(bloqueioRepository.findByIdAndMedicoId(50L, 2L)).thenReturn(Optional.of(existente));

        service.remover(2L, 50L, PROPRIO_MEDICO);

        InOrder ordem = inOrder(medicoRepository, bloqueioRepository);
        ordem.verify(medicoRepository).findByIdParaAtualizacao(2L);
        ordem.verify(bloqueioRepository).delete(existente);
        ordem.verify(bloqueioRepository).flush();
    }

    @Test
    void removerBloqueioDeOutroMedicoOuInexistenteRetorna404() {
        medicoExiste();
        when(bloqueioRepository.findByIdAndMedicoId(50L, 2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.remover(2L, 50L, RECEPCAO))
                .isInstanceOf(RecursoNaoEncontradoException.class);
        verify(bloqueioRepository, never()).delete(any());
    }
}
