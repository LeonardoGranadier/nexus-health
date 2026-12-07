package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Consulta;
import com.exemplo.agendamento.domain.Especialidade;
import com.exemplo.agendamento.domain.HistoricoHorarioConsulta;
import com.exemplo.agendamento.domain.Medico;
import com.exemplo.agendamento.domain.Paciente;
import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.StatusConsulta;
import com.exemplo.agendamento.dto.ConsultaResponse;
import com.exemplo.agendamento.dto.HistoricoHorarioResponse;
import com.exemplo.agendamento.dto.ReagendarConsultaRequest;
import com.exemplo.agendamento.dto.ResponsavelResponse;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.ConsultaRepository;
import com.exemplo.agendamento.repository.HistoricoHorarioConsultaRepository;
import com.exemplo.agendamento.repository.MedicoRepository;
import com.exemplo.agendamento.repository.PacienteRepository;
import com.exemplo.agendamento.repository.ParticipantesConsulta;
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
import java.time.Duration;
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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReagendamentoServiceTest {

    private static final Instant AGORA = Instant.parse("2030-01-10T12:00:00Z");
    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final UsuarioLogado RECEPCAO =
            new UsuarioLogado(100L, Papel.RECEPCAO, null, null, UUID.randomUUID());
    /** Paciente 1 e médico 2 são os participantes da consulta destes testes. */
    private static final UsuarioLogado PACIENTE_DA_CONSULTA =
            new UsuarioLogado(201L, Papel.PACIENTE, 1L, null, UUID.randomUUID());
    private static final UsuarioLogado OUTRO_PACIENTE =
            new UsuarioLogado(202L, Papel.PACIENTE, 5L, null, UUID.randomUUID());
    private static final UsuarioLogado MEDICO_DA_CONSULTA =
            new UsuarioLogado(301L, Papel.MEDICO, null, 2L, UUID.randomUUID());
    private static final UsuarioLogado OUTRO_MEDICO =
            new UsuarioLogado(302L, Papel.MEDICO, null, 9L, UUID.randomUUID());
    private static final Long CONSULTA_ID = 10L;
    private static final Instant INICIO_ATUAL = AGORA.plus(Duration.ofDays(1));
    private static final Instant NOVO_INICIO = AGORA.plus(Duration.ofDays(2));

    @Mock
    private ConsultaRepository consultaRepository;
    @Mock
    private HistoricoHorarioConsultaRepository historicoRepository;
    @Mock
    private MedicoRepository medicoRepository;
    @Mock
    private PacienteRepository pacienteRepository;
    @Mock
    private VerificadorDeDisponibilidade verificadorDeDisponibilidade;
    @Mock
    private AuditoriaPacienteService auditoria;
    @Mock
    private NotificacaoOutboxService notificacoes;

    private ReagendamentoService service;
    private Paciente paciente;
    private Medico medico;

    @BeforeEach
    void setUp() {
        service = new ReagendamentoService(consultaRepository, historicoRepository, medicoRepository,
                pacienteRepository, verificadorDeDisponibilidade, Clock.fixed(AGORA, ZoneOffset.UTC), ZONA, auditoria, notificacoes);
        paciente = new Paciente("Paciente Fictício", "52998224725", "p@exemplo.com", null,
                LocalDate.of(1990, 1, 1), AGORA);
        ReflectionTestUtils.setField(paciente, "id", 1L);
        medico = new Medico("Médico Fictício", "1234/SP", Especialidade.CLINICA_GERAL, "m@exemplo.com", AGORA);
        ReflectionTestUtils.setField(medico, "id", 2L);
    }

    private Consulta consultaExistente(Instant inicio) {
        Consulta consulta = Consulta.agendar(paciente, medico, inicio, AGORA.minus(Duration.ofDays(1)));
        ReflectionTestUtils.setField(consulta, "id", CONSULTA_ID);
        when(consultaRepository.findParticipantesById(CONSULTA_ID))
                .thenReturn(Optional.of(new ParticipantesConsulta(2L, 1L)));
        when(medicoRepository.findByIdParaAtualizacao(2L)).thenReturn(Optional.of(medico));
        when(pacienteRepository.findByIdParaAtualizacao(1L)).thenReturn(Optional.of(paciente));
        when(consultaRepository.findByIdParaAtualizacao(CONSULTA_ID)).thenReturn(Optional.of(consulta));
        return consulta;
    }

    private ReagendamentoService servicoCom(Clock relogio) {
        return new ReagendamentoService(consultaRepository, historicoRepository, medicoRepository,
                pacienteRepository, verificadorDeDisponibilidade, relogio, ZONA, auditoria, notificacoes);
    }

    private ReagendarConsultaRequest requisicao(Instant novoInicio, String motivo) {
        return new ReagendarConsultaRequest(novoInicio.atOffset(ZoneOffset.UTC), motivo);
    }

    @Test
    void reagendaGravandoHorarioAnteriorNoHistorico() {
        Consulta consulta = consultaExistente(INICIO_ATUAL);

        ConsultaResponse resposta = service.reagendar(CONSULTA_ID, requisicao(NOVO_INICIO, "  Viagem  "), RECEPCAO);

        assertThat(resposta.id()).isEqualTo(CONSULTA_ID);
        assertThat(resposta.status()).isEqualTo(StatusConsulta.AGENDADA);
        assertThat(resposta.inicio().toInstant()).isEqualTo(NOVO_INICIO);
        assertThat(resposta.fim().toInstant()).isEqualTo(NOVO_INICIO.plus(Consulta.DURACAO));
        assertThat(consulta.getInicio()).isEqualTo(NOVO_INICIO);

        ArgumentCaptor<HistoricoHorarioConsulta> captor = ArgumentCaptor.forClass(HistoricoHorarioConsulta.class);
        verify(historicoRepository).save(captor.capture());
        HistoricoHorarioConsulta historico = captor.getValue();
        assertThat(historico.getInicioAnterior()).isEqualTo(INICIO_ATUAL);
        assertThat(historico.getFimAnterior()).isEqualTo(INICIO_ATUAL.plus(Consulta.DURACAO));
        assertThat(historico.getInicioNovo()).isEqualTo(NOVO_INICIO);
        assertThat(historico.getMotivo()).isEqualTo("Viagem");
        assertThat(historico.getReagendadaEm()).isEqualTo(AGORA);
        verify(consultaRepository).flush();
    }

    @Test
    void travaMedicoPacienteEConsultaNessaOrdem() {
        consultaExistente(INICIO_ATUAL);

        service.reagendar(CONSULTA_ID, requisicao(NOVO_INICIO, null), RECEPCAO);

        InOrder ordem = inOrder(consultaRepository, medicoRepository, pacienteRepository);
        ordem.verify(consultaRepository).findParticipantesById(CONSULTA_ID);
        ordem.verify(medicoRepository).findByIdParaAtualizacao(2L);
        ordem.verify(pacienteRepository).findByIdParaAtualizacao(1L);
        ordem.verify(consultaRepository).findByIdParaAtualizacao(CONSULTA_ID);
    }

    @Test
    void conflitoIgnoraAPropriaConsultaEUsaIntervaloDe30Minutos() {
        consultaExistente(INICIO_ATUAL);
        // novo horário sobrepõe o atual: só a própria consulta ocupa esse intervalo
        Instant novoInicio = INICIO_ATUAL.plus(Duration.ofMinutes(30));

        service.reagendar(CONSULTA_ID, requisicao(novoInicio, null), RECEPCAO);

        Instant novoFim = novoInicio.plus(Duration.ofMinutes(30));
        verify(consultaRepository).existeConflitoDoMedicoIgnorandoConsulta(2L, novoInicio, novoFim, CONSULTA_ID);
        verify(consultaRepository).existeConflitoDoPacienteIgnorandoConsulta(1L, novoInicio, novoFim, CONSULTA_ID);
    }

    @Test
    void motivoEmBrancoViraNulo() {
        consultaExistente(INICIO_ATUAL);

        service.reagendar(CONSULTA_ID, new ReagendarConsultaRequest(
                OffsetDateTime.parse("2030-01-12T09:00:00-03:00"), "   "), RECEPCAO);

        ArgumentCaptor<HistoricoHorarioConsulta> captor = ArgumentCaptor.forClass(HistoricoHorarioConsulta.class);
        verify(historicoRepository).save(captor.capture());
        assertThat(captor.getValue().getMotivo()).isNull();
        assertThat(captor.getValue().getInicioNovo()).isEqualTo(Instant.parse("2030-01-12T12:00:00Z"));
    }

    @Test
    void permiteReagendarExatamenteDuasHorasAntes() {
        consultaExistente(AGORA.plus(Duration.ofHours(2)));

        ConsultaResponse resposta = service.reagendar(CONSULTA_ID, requisicao(NOVO_INICIO, null), RECEPCAO);

        assertThat(resposta.inicio().toInstant()).isEqualTo(NOVO_INICIO);
    }

    @Test
    void rejeitaReagendamentoComMenosDeDuasHoras() {
        Consulta consulta = consultaExistente(AGORA.plus(Duration.ofHours(2)).minusSeconds(1));
        Instant inicioOriginal = consulta.getInicio();

        assertThatThrownBy(() -> service.reagendar(CONSULTA_ID, requisicao(NOVO_INICIO, null), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("2 horas");
        assertThat(consulta.getInicio()).isEqualTo(inicioOriginal);
        verifyNoInteractions(historicoRepository);
    }

    @Test
    void rejeitaReagendarConsultaCancelada() {
        Consulta consulta = consultaExistente(INICIO_ATUAL);
        consulta.cancelar("Viagem", AGORA, RECEPCAO.comoResponsavel());

        assertThatThrownBy(() -> service.reagendar(CONSULTA_ID, requisicao(NOVO_INICIO, null), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("Não é permitido reagendar uma consulta cancelada");
        assertThat(consulta.getInicio()).isEqualTo(INICIO_ATUAL);
        verifyNoInteractions(historicoRepository);
    }

    @Test
    void prazoDeDuasHorasUsaRelogioLidoDepoisDosLocks() {
        Instant inicioAtual = AGORA.plus(Duration.ofHours(2)).plusSeconds(30);
        Consulta consulta = consultaExistente(inicioAtual);
        ReagendamentoService servico = servicoCom(new RelogioSequencial(AGORA, AGORA.plusSeconds(60)));

        assertThatThrownBy(() -> servico.reagendar(CONSULTA_ID, requisicao(NOVO_INICIO, null), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("2 horas");
        assertThat(consulta.getInicio()).isEqualTo(inicioAtual);
        verifyNoInteractions(historicoRepository);
    }

    @Test
    void reagendadaEmUsaRelogioLidoDepoisDosLocks() {
        consultaExistente(INICIO_ATUAL);
        ReagendamentoService servico = servicoCom(new RelogioSequencial(AGORA, AGORA.plusSeconds(5)));

        servico.reagendar(CONSULTA_ID, requisicao(NOVO_INICIO, null), RECEPCAO);

        ArgumentCaptor<HistoricoHorarioConsulta> captor = ArgumentCaptor.forClass(HistoricoHorarioConsulta.class);
        verify(historicoRepository).save(captor.capture());
        assertThat(captor.getValue().getReagendadaEm()).isEqualTo(AGORA.plusSeconds(5));
    }

    @Test
    void regrasDeStatusSaoValidadasAntesDosConflitos() {
        Consulta consulta = consultaExistente(INICIO_ATUAL);
        consulta.cancelar("Viagem", AGORA, RECEPCAO.comoResponsavel());
        lenient().when(consultaRepository.existeConflitoDoMedicoIgnorandoConsulta(any(), any(), any(), any()))
                .thenReturn(true);
        lenient().when(consultaRepository.existeConflitoDoPacienteIgnorandoConsulta(any(), any(), any(), any()))
                .thenReturn(true);

        assertThatThrownBy(() -> service.reagendar(CONSULTA_ID, requisicao(NOVO_INICIO, null), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("Não é permitido reagendar uma consulta cancelada");
        verify(consultaRepository, never()).existeConflitoDoMedicoIgnorandoConsulta(any(), any(), any(), any());
        verifyNoInteractions(historicoRepository);
    }

    @Test
    void rejeitaNovoHorarioNoPassadoSemConsultarBanco() {
        assertThatThrownBy(() -> service.reagendar(CONSULTA_ID, requisicao(AGORA.minusSeconds(60), null), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("passado");
        assertThatThrownBy(() -> service.reagendar(CONSULTA_ID, requisicao(AGORA, null), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class);
        verifyNoInteractions(consultaRepository, medicoRepository, pacienteRepository, historicoRepository);
    }

    @Test
    void rejeitaNovoHorarioIgualAoAtual() {
        consultaExistente(INICIO_ATUAL);

        assertThatThrownBy(() -> service.reagendar(CONSULTA_ID, requisicao(INICIO_ATUAL, null), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("diferente");
        verifyNoInteractions(historicoRepository);
    }

    @Test
    void rejeitaQuandoMedicoTemOutraConsultaNoNovoHorario() {
        Consulta consulta = consultaExistente(INICIO_ATUAL);
        when(consultaRepository.existeConflitoDoMedicoIgnorandoConsulta(any(), any(), any(), any())).thenReturn(true);

        assertThatThrownBy(() -> service.reagendar(CONSULTA_ID, requisicao(NOVO_INICIO, null), RECEPCAO))
                .isInstanceOf(ConflitoException.class)
                .hasMessageContaining("médico");
        assertThat(consulta.getInicio()).isEqualTo(INICIO_ATUAL);
        verifyNoInteractions(historicoRepository);
    }

    @Test
    void rejeitaQuandoPacienteTemOutraConsultaNoNovoHorario() {
        Consulta consulta = consultaExistente(INICIO_ATUAL);
        when(consultaRepository.existeConflitoDoMedicoIgnorandoConsulta(any(), any(), any(), any())).thenReturn(false);
        when(consultaRepository.existeConflitoDoPacienteIgnorandoConsulta(any(), any(), any(), any())).thenReturn(true);

        assertThatThrownBy(() -> service.reagendar(CONSULTA_ID, requisicao(NOVO_INICIO, null), RECEPCAO))
                .isInstanceOf(ConflitoException.class)
                .hasMessageContaining("paciente");
        assertThat(consulta.getInicio()).isEqualTo(INICIO_ATUAL);
        verify(historicoRepository, never()).save(any());
    }

    @Test
    void rejeitaConsultaInexistente() {
        when(consultaRepository.findParticipantesById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reagendar(99L, requisicao(NOVO_INICIO, null), RECEPCAO))
                .isInstanceOf(RecursoNaoEncontradoException.class)
                .hasMessageContaining("Consulta");
        verifyNoInteractions(medicoRepository, pacienteRepository, historicoRepository);
    }

    @Test
    void historicoDeConsultaInexistenteRetorna404() {
        when(consultaRepository.findParticipantesById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.historico(99L, RECEPCAO)).isInstanceOf(RecursoNaoEncontradoException.class);
        verifyNoInteractions(historicoRepository);
    }

    @Test
    void historicoConverteHorariosParaZonaDeExibicao() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO_ATUAL, AGORA);
        HistoricoHorarioConsulta h = consulta.reagendar(NOVO_INICIO, "x", AGORA, RECEPCAO.comoResponsavel());
        when(consultaRepository.findParticipantesById(CONSULTA_ID))
                .thenReturn(Optional.of(new ParticipantesConsulta(2L, 1L)));
        when(historicoRepository.findByConsultaIdOrderByReagendadaEmAscIdAsc(CONSULTA_ID)).thenReturn(List.of(h));

        List<HistoricoHorarioResponse> historico = service.historico(CONSULTA_ID, RECEPCAO);

        assertThat(historico).singleElement().satisfies(r -> {
            assertThat(r.inicioAnterior()).isEqualTo(INICIO_ATUAL.atZone(ZONA).toOffsetDateTime());
            assertThat(r.inicioNovo()).isEqualTo(NOVO_INICIO.atZone(ZONA).toOffsetDateTime());
            assertThat(r.motivo()).isEqualTo("x");
        });
    }

    private void participantesExistem() {
        when(consultaRepository.findParticipantesById(CONSULTA_ID))
                .thenReturn(Optional.of(new ParticipantesConsulta(2L, 1L)));
    }

    @Test
    void reagendamentoGravaResponsavelNoHistorico() {
        consultaExistente(INICIO_ATUAL);

        service.reagendar(CONSULTA_ID, requisicao(NOVO_INICIO, null), PACIENTE_DA_CONSULTA);

        ArgumentCaptor<HistoricoHorarioConsulta> captor = ArgumentCaptor.forClass(HistoricoHorarioConsulta.class);
        verify(historicoRepository).save(captor.capture());
        assertThat(captor.getValue().getReagendadaPorId()).isEqualTo(201L);
        assertThat(captor.getValue().getReagendadaPorPapel()).isEqualTo(Papel.PACIENTE);
    }

    @Test
    void outroPacienteNaoEnxergaConsultaAoReagendar() {
        participantesExistem();

        assertThatThrownBy(() -> service.reagendar(CONSULTA_ID, requisicao(NOVO_INICIO, null), OUTRO_PACIENTE))
                .isInstanceOf(RecursoNaoEncontradoException.class)
                .hasMessageContaining("Consulta");
        verify(consultaRepository, never()).findByIdParaAtualizacao(any());
        verifyNoInteractions(medicoRepository, pacienteRepository, historicoRepository);
    }

    @Test
    void outroMedicoNaoEnxergaConsultaAoReagendar() {
        participantesExistem();

        assertThatThrownBy(() -> service.reagendar(CONSULTA_ID, requisicao(NOVO_INICIO, null), OUTRO_MEDICO))
                .isInstanceOf(RecursoNaoEncontradoException.class);
        verifyNoInteractions(medicoRepository, pacienteRepository, historicoRepository);
    }

    @Test
    void medicoDaConsultaNaoReagenda() {
        participantesExistem();

        assertThatThrownBy(() -> service.reagendar(CONSULTA_ID, requisicao(NOVO_INICIO, null),
                MEDICO_DA_CONSULTA))
                .isInstanceOf(AccessDeniedException.class);
        verify(consultaRepository, never()).findByIdParaAtualizacao(any());
        verifyNoInteractions(medicoRepository, pacienteRepository, historicoRepository);
    }

    @Test
    void historicoDeConsultaAlheiaResponde404() {
        participantesExistem();

        assertThatThrownBy(() -> service.historico(CONSULTA_ID, OUTRO_PACIENTE))
                .isInstanceOf(RecursoNaoEncontradoException.class);
        assertThatThrownBy(() -> service.historico(CONSULTA_ID, OUTRO_MEDICO))
                .isInstanceOf(RecursoNaoEncontradoException.class);
        verifyNoInteractions(historicoRepository);
    }

    @Test
    void medicoDaConsultaVeHistoricoComResponsavel() {
        Consulta consulta = Consulta.agendar(paciente, medico, INICIO_ATUAL, AGORA);
        HistoricoHorarioConsulta h = consulta.reagendar(NOVO_INICIO, null, AGORA,
                PACIENTE_DA_CONSULTA.comoResponsavel());
        participantesExistem();
        when(historicoRepository.findByConsultaIdOrderByReagendadaEmAscIdAsc(CONSULTA_ID)).thenReturn(List.of(h));

        List<HistoricoHorarioResponse> historico = service.historico(CONSULTA_ID, MEDICO_DA_CONSULTA);

        assertThat(historico).singleElement()
                .extracting(HistoricoHorarioResponse::reagendadaPor)
                .isEqualTo(new ResponsavelResponse(201L, Papel.PACIENTE));
    }

    /** Devolve {@code primeira} na primeira leitura e {@code seguintes} nas demais. */
    private static final class RelogioSequencial extends Clock {

        private final Instant primeira;
        private final Instant seguintes;
        private int leituras;

        RelogioSequencial(Instant primeira, Instant seguintes) {
            this.primeira = primeira;
            this.seguintes = seguintes;
        }

        @Override
        public Instant instant() {
            return leituras++ == 0 ? primeira : seguintes;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
