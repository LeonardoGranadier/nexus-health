package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Consulta;
import com.exemplo.agendamento.domain.DocumentoLegal;
import com.exemplo.agendamento.domain.Especialidade;
import com.exemplo.agendamento.domain.Medico;
import com.exemplo.agendamento.domain.Paciente;
import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.StatusConsulta;
import com.exemplo.agendamento.domain.TipoDocumentoLegal;
import com.exemplo.agendamento.dto.AgendarConsultaRequest;
import com.exemplo.agendamento.dto.CancelarConsultaRequest;
import com.exemplo.agendamento.dto.ConsultaResponse;
import com.exemplo.agendamento.dto.ResponsavelResponse;
import com.exemplo.agendamento.exception.AceitePendenteException;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.ConsultaRepository;
import com.exemplo.agendamento.repository.MedicoRepository;
import com.exemplo.agendamento.repository.PacienteRepository;
import com.exemplo.agendamento.security.UsuarioLogado;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConsultaServiceTest {

    private static final Instant AGORA = Instant.parse("2030-01-10T12:00:00Z");
    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final OffsetDateTime INICIO_PADRAO = OffsetDateTime.parse("2030-01-15T14:00:00-03:00");
    private static final UsuarioLogado RECEPCAO =
            new UsuarioLogado(100L, Papel.RECEPCAO, null, null, UUID.randomUUID());
    /** Paciente 1 e médico 2 são os participantes das consultas destes testes. */
    private static final UsuarioLogado PACIENTE_DA_CONSULTA =
            new UsuarioLogado(201L, Papel.PACIENTE, 1L, null, UUID.randomUUID());
    private static final UsuarioLogado OUTRO_PACIENTE =
            new UsuarioLogado(202L, Papel.PACIENTE, 5L, null, UUID.randomUUID());
    private static final UsuarioLogado MEDICO_DA_CONSULTA =
            new UsuarioLogado(301L, Papel.MEDICO, null, 2L, UUID.randomUUID());
    private static final UsuarioLogado OUTRO_MEDICO =
            new UsuarioLogado(302L, Papel.MEDICO, null, 9L, UUID.randomUUID());

    @Mock
    private ConsultaRepository consultaRepository;
    @Mock
    private MedicoRepository medicoRepository;
    @Mock
    private PacienteRepository pacienteRepository;
    @Mock
    private AceiteService aceiteService;
    @Mock
    private VerificadorDeDisponibilidade verificadorDeDisponibilidade;
    @Mock
    private AuditoriaPacienteService auditoria;
    @Mock
    private NotificacaoOutboxService notificacoes;

    private ConsultaService service;
    private Paciente paciente;
    private Medico medico;

    @BeforeEach
    void setUp() {
        service = new ConsultaService(consultaRepository, medicoRepository, pacienteRepository, aceiteService,
                verificadorDeDisponibilidade, Clock.fixed(AGORA, ZoneOffset.UTC), ZONA, auditoria, notificacoes);
        paciente = new Paciente("Paciente Fictício", "52998224725", "p@exemplo.com", null,
                LocalDate.of(1990, 1, 1), AGORA);
        ReflectionTestUtils.setField(paciente, "id", 1L);
        medico = new Medico("Médico Fictício", "1234/SP", Especialidade.CLINICA_GERAL, "m@exemplo.com", AGORA);
        ReflectionTestUtils.setField(medico, "id", 2L);
    }

    private AgendarConsultaRequest requisicao(OffsetDateTime inicio) {
        return new AgendarConsultaRequest(1L, 2L, inicio);
    }

    private ConsultaService servicoCom(Clock relogio) {
        return new ConsultaService(consultaRepository, medicoRepository, pacienteRepository, aceiteService,
                verificadorDeDisponibilidade, relogio,
                ZONA, auditoria, notificacoes);
    }

    private void cadastrosExistem() {
        when(medicoRepository.findByIdParaAtualizacao(2L)).thenReturn(Optional.of(medico));
        when(pacienteRepository.findByIdParaAtualizacao(1L)).thenReturn(Optional.of(paciente));
    }

    @Test
    void agendaConsultaComDuracaoDe30MinutosETravaMedicoAntesDoPaciente() {
        cadastrosExistem();
        when(consultaRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        OffsetDateTime inicio = OffsetDateTime.parse("2030-01-15T14:00:00-03:00");

        ConsultaResponse resposta = service.agendar(requisicao(inicio), RECEPCAO);

        ArgumentCaptor<Consulta> captor = ArgumentCaptor.forClass(Consulta.class);
        verify(consultaRepository).saveAndFlush(captor.capture());
        Consulta salva = captor.getValue();
        assertThat(salva.getInicio()).isEqualTo(inicio.toInstant());
        assertThat(salva.getFim()).isEqualTo(inicio.toInstant().plus(Duration.ofMinutes(30)));
        assertThat(salva.getStatus()).isEqualTo(StatusConsulta.AGENDADA);
        assertThat(resposta.inicio()).isEqualTo(inicio);

        InOrder ordem = inOrder(medicoRepository, pacienteRepository);
        ordem.verify(medicoRepository).findByIdParaAtualizacao(2L);
        ordem.verify(pacienteRepository).findByIdParaAtualizacao(1L);
    }

    @Test
    void exigeAceitesVigentesDepoisDeTravarPacienteEAntesDeGravar() {
        cadastrosExistem();
        when(consultaRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        service.agendar(requisicao(INICIO_PADRAO), RECEPCAO);

        InOrder ordem = inOrder(medicoRepository, pacienteRepository, aceiteService, consultaRepository);
        ordem.verify(medicoRepository).findByIdParaAtualizacao(2L);
        ordem.verify(pacienteRepository).findByIdParaAtualizacao(1L);
        ordem.verify(aceiteService).exigirAceitesVigentes(1L);
        ordem.verify(consultaRepository).saveAndFlush(any());
    }

    @Test
    void naoAgendaSemAceiteDaVersaoVigente() {
        cadastrosExistem();
        DocumentoLegal termos = new DocumentoLegal(TipoDocumentoLegal.TERMOS_DE_USO, "2.0", "Termos fictícios",
                "Texto fictício", AGORA);
        doThrow(new AceitePendenteException(List.of(termos))).when(aceiteService).exigirAceitesVigentes(1L);

        assertThatThrownBy(() -> service.agendar(requisicao(INICIO_PADRAO), RECEPCAO))
                .isInstanceOf(AceitePendenteException.class)
                .hasMessageContaining("Termos de uso (versão 2.0)");
        verify(consultaRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejeitaSegundosDoHorarioInformado() {
        cadastrosExistem();
        assertThatThrownBy(() -> service.agendar(requisicao(
                OffsetDateTime.parse("2030-01-15T14:00:42.5-03:00")), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class);
        verify(consultaRepository, never()).saveAndFlush(any());
    }

    @Test
    void leRelogioDepoisDosLocksParaRegistrarCriacao() {
        cadastrosExistem();
        when(consultaRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        ConsultaService servico = servicoCom(new RelogioSequencial(AGORA, AGORA.plusSeconds(5)));

        servico.agendar(requisicao(INICIO_PADRAO), RECEPCAO);

        ArgumentCaptor<Consulta> captor = ArgumentCaptor.forClass(Consulta.class);
        verify(consultaRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getCriadoEm()).isEqualTo(AGORA.plusSeconds(5));
    }

    @Test
    void agendamentoNoPassadoDetectadoDepoisDosLocks() {
        cadastrosExistem();
        ConsultaService servico = servicoCom(new RelogioSequencial(AGORA, AGORA.plusSeconds(60)));

        assertThatThrownBy(() -> servico.agendar(
                requisicao(AGORA.plusSeconds(30).atOffset(ZoneOffset.UTC)), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("passado");
        verify(medicoRepository).findByIdParaAtualizacao(2L);
        verify(pacienteRepository).findByIdParaAtualizacao(1L);
        verify(consultaRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejeitaAgendamentoNoPassadoOuNoInstanteAtual() {
        assertThatThrownBy(() -> service.agendar(
                requisicao(AGORA.minusSeconds(60).atOffset(ZoneOffset.UTC)), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("passado");
        assertThatThrownBy(() -> service.agendar(requisicao(AGORA.atOffset(ZoneOffset.UTC)), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class);
        verifyNoInteractions(medicoRepository, pacienteRepository, consultaRepository);
    }

    @Test
    void rejeitaQuandoMedicoTemConsultaSobreposta() {
        cadastrosExistem();
        when(consultaRepository.existeConflitoDoMedico(any(), any(), any())).thenReturn(true);

        assertThatThrownBy(() -> service.agendar(requisicao(INICIO_PADRAO), RECEPCAO))
                .isInstanceOf(ConflitoException.class)
                .hasMessageContaining("médico");
        verify(consultaRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejeitaQuandoPacienteTemConsultaSimultanea() {
        cadastrosExistem();
        when(consultaRepository.existeConflitoDoMedico(any(), any(), any())).thenReturn(false);
        when(consultaRepository.existeConflitoDoPaciente(any(), any(), any())).thenReturn(true);

        assertThatThrownBy(() -> service.agendar(requisicao(INICIO_PADRAO), RECEPCAO))
                .isInstanceOf(ConflitoException.class)
                .hasMessageContaining("paciente");
        verify(consultaRepository, never()).saveAndFlush(any());
    }

    @Test
    void consultaDeConflitoUsaIntervaloDe30Minutos() {
        cadastrosExistem();
        when(consultaRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        Instant inicio = Instant.parse("2030-01-15T17:00:00Z");

        service.agendar(requisicao(inicio.atOffset(ZoneOffset.UTC)), RECEPCAO);

        verify(consultaRepository).existeConflitoDoMedico(2L, inicio, inicio.plusSeconds(1800));
        verify(consultaRepository).existeConflitoDoPaciente(1L, inicio, inicio.plusSeconds(1800));
    }

    @Test
    void rejeitaMedicoInexistente() {
        when(medicoRepository.findByIdParaAtualizacao(2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.agendar(requisicao(INICIO_PADRAO), RECEPCAO))
                .isInstanceOf(RecursoNaoEncontradoException.class)
                .hasMessageContaining("Médico");
    }

    @Test
    void cancelaComAntecedenciaSuficienteMantendoRegistro() {
        Consulta consulta = Consulta.agendar(paciente, medico, AGORA.plus(Duration.ofHours(2)), AGORA);
        when(consultaRepository.findByIdParaAtualizacao(10L)).thenReturn(Optional.of(consulta));

        ConsultaResponse resposta = service.cancelar(10L, new CancelarConsultaRequest("  Viagem  "), RECEPCAO);

        assertThat(resposta.status()).isEqualTo(StatusConsulta.CANCELADA);
        assertThat(resposta.motivoCancelamento()).isEqualTo("Viagem");
        assertThat(consulta.getCanceladaEm()).isEqualTo(AGORA);
        verify(consultaRepository, never()).delete(any(Consulta.class));
        verify(consultaRepository, never()).deleteById(any());
    }

    @Test
    void rejeitaCancelamentoComMenosDeDuasHoras() {
        Consulta consulta = Consulta.agendar(paciente, medico,
                AGORA.plus(Duration.ofHours(2)).minusSeconds(1), AGORA);
        when(consultaRepository.findByIdParaAtualizacao(10L)).thenReturn(Optional.of(consulta));

        assertThatThrownBy(() -> service.cancelar(10L, new CancelarConsultaRequest("x"), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("2 horas");
        assertThat(consulta.getStatus()).isEqualTo(StatusConsulta.AGENDADA);
    }

    @Test
    void cancelamentoUsaRelogioLidoDepoisDoLock() {
        Consulta consulta = Consulta.agendar(paciente, medico,
                AGORA.plus(Duration.ofHours(2)).plusSeconds(30), AGORA);
        when(consultaRepository.findByIdParaAtualizacao(10L)).thenReturn(Optional.of(consulta));
        ConsultaService servico = servicoCom(new RelogioSequencial(AGORA.plusSeconds(60), AGORA.plusSeconds(60)));

        assertThatThrownBy(() -> servico.cancelar(10L, new CancelarConsultaRequest("x"), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("2 horas");
        assertThat(consulta.getStatus()).isEqualTo(StatusConsulta.AGENDADA);
    }

    @Test
    void rejeitaCancelarConsultaJaCancelada() {
        Consulta consulta = Consulta.agendar(paciente, medico, AGORA.plus(Duration.ofDays(1)), AGORA);
        consulta.cancelar("primeiro", AGORA, RECEPCAO.comoResponsavel());
        when(consultaRepository.findByIdParaAtualizacao(10L)).thenReturn(Optional.of(consulta));

        assertThatThrownBy(() -> service.cancelar(10L, new CancelarConsultaRequest("segundo"), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("já está cancelada");
        assertThat(consulta.getMotivoCancelamento()).isEqualTo("primeiro");
    }

    @Test
    void rejeitaCancelarConsultaInexistente() {
        when(consultaRepository.findByIdParaAtualizacao(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.cancelar(99L, new CancelarConsultaRequest("x"), RECEPCAO))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    @Test
    void listagemRejeitaIntervaloInvertido() {
        OffsetDateTime de = OffsetDateTime.parse("2030-01-15T00:00:00Z");
        assertThatThrownBy(() -> service.listar(null, null, null, de, de.minusDays(1), null, RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class);
    }

    private Consulta consultaExistente() {
        Consulta consulta = Consulta.agendar(paciente, medico, AGORA.plus(Duration.ofDays(1)), AGORA);
        ReflectionTestUtils.setField(consulta, "id", 10L);
        return consulta;
    }

    @Test
    void pacienteAgendaParaSiMesmo() {
        cadastrosExistem();
        when(consultaRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        ConsultaResponse resposta = service.agendar(requisicao(INICIO_PADRAO), PACIENTE_DA_CONSULTA);

        assertThat(resposta.paciente().id()).isEqualTo(1L);
        assertThat(resposta.status()).isEqualTo(StatusConsulta.AGENDADA);
        verify(consultaRepository).saveAndFlush(any());
    }

    @Test
    void pacienteNaoAgendaParaOutroPaciente() {
        assertThatThrownBy(() -> service.agendar(requisicao(INICIO_PADRAO), OUTRO_PACIENTE))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(medicoRepository, pacienteRepository, consultaRepository, aceiteService);
    }

    @Test
    void medicoNaoAgenda() {
        assertThatThrownBy(() -> service.agendar(requisicao(INICIO_PADRAO), MEDICO_DA_CONSULTA))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(medicoRepository, pacienteRepository, consultaRepository, aceiteService);
    }

    @Test
    void buscarConsultaDeOutroPacienteResponde404() {
        when(consultaRepository.findDetalhadaById(10L)).thenReturn(Optional.of(consultaExistente()));

        assertThatThrownBy(() -> service.buscar(10L, OUTRO_PACIENTE))
                .isInstanceOf(RecursoNaoEncontradoException.class)
                .hasMessageContaining("Consulta");
    }

    @Test
    void buscarConsultaDeOutroMedicoResponde404() {
        when(consultaRepository.findDetalhadaById(10L)).thenReturn(Optional.of(consultaExistente()));

        assertThatThrownBy(() -> service.buscar(10L, OUTRO_MEDICO))
                .isInstanceOf(RecursoNaoEncontradoException.class)
                .hasMessageContaining("Consulta");
    }

    @Test
    void medicoEPacienteDaConsultaEnxergamAConsulta() {
        when(consultaRepository.findDetalhadaById(10L)).thenReturn(Optional.of(consultaExistente()));

        assertThat(service.buscar(10L, MEDICO_DA_CONSULTA).id()).isEqualTo(10L);
        assertThat(service.buscar(10L, PACIENTE_DA_CONSULTA).id()).isEqualTo(10L);
        assertThat(service.buscar(10L, RECEPCAO).id()).isEqualTo(10L);
    }

    @Test
    void medicoDaConsultaNaoCancela() {
        Consulta consulta = consultaExistente();
        when(consultaRepository.findByIdParaAtualizacao(10L)).thenReturn(Optional.of(consulta));

        assertThatThrownBy(() -> service.cancelar(10L, new CancelarConsultaRequest("x"), MEDICO_DA_CONSULTA))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(consulta.getStatus()).isEqualTo(StatusConsulta.AGENDADA);
        verify(consultaRepository, never()).flush();
    }

    @Test
    void outroPacienteNaoEnxergaConsultaAoCancelar() {
        Consulta consulta = consultaExistente();
        when(consultaRepository.findByIdParaAtualizacao(10L)).thenReturn(Optional.of(consulta));

        assertThatThrownBy(() -> service.cancelar(10L, new CancelarConsultaRequest("x"), OUTRO_PACIENTE))
                .isInstanceOf(RecursoNaoEncontradoException.class);
        assertThat(consulta.getStatus()).isEqualTo(StatusConsulta.AGENDADA);
        verify(consultaRepository, never()).flush();
    }

    @Test
    void cancelamentoGravaResponsavel() {
        Consulta consulta = consultaExistente();
        when(consultaRepository.findByIdParaAtualizacao(10L)).thenReturn(Optional.of(consulta));

        ConsultaResponse resposta = service.cancelar(10L, new CancelarConsultaRequest("Viagem"),
                PACIENTE_DA_CONSULTA);

        assertThat(consulta.getCanceladaPorId()).isEqualTo(201L);
        assertThat(consulta.getCanceladaPorPapel()).isEqualTo(Papel.PACIENTE);
        assertThat(resposta.canceladaPor()).isEqualTo(new ResponsavelResponse(201L, Papel.PACIENTE));
        verify(consultaRepository).flush();
    }

    @Test
    void listagemDoPacienteFicaRestritaAoProprioPaciente() {
        when(consultaRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());

        service.listar(null, null, null, null, null, PageRequest.of(0, 20), PACIENTE_DA_CONSULTA);

        FiltroAplicado filtro = aplicarFiltroUsado();
        verify(filtro.cb()).equal(filtro.idDoPaciente(), 1L);
        verify(filtro.cb(), never()).equal(eq(filtro.idDoMedico()), any(Object.class));
    }

    @Test
    void listagemDoPacienteAceitaOProprioId() {
        when(consultaRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());

        service.listar(null, 1L, null, null, null, PageRequest.of(0, 20), PACIENTE_DA_CONSULTA);

        verify(aplicarFiltroUsado().cb()).equal(any(Path.class), eq(1L));
    }

    @Test
    void pacienteNaoListaConsultasDeOutroPaciente() {
        assertThatThrownBy(() -> service.listar(null, 5L, null, null, null, PageRequest.of(0, 20),
                PACIENTE_DA_CONSULTA))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(consultaRepository);
    }

    @Test
    void listagemDoMedicoFicaRestritaAPropriaAgenda() {
        when(consultaRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());

        service.listar(null, null, null, null, null, PageRequest.of(0, 20), MEDICO_DA_CONSULTA);

        FiltroAplicado filtro = aplicarFiltroUsado();
        verify(filtro.cb()).equal(filtro.idDoMedico(), 2L);
        verify(filtro.cb(), never()).equal(eq(filtro.idDoPaciente()), any(Object.class));
    }

    @Test
    void medicoNaoListaAgendaDeOutroMedico() {
        assertThatThrownBy(() -> service.listar(9L, null, null, null, null, PageRequest.of(0, 20),
                MEDICO_DA_CONSULTA))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(consultaRepository);
    }

    @Test
    void listagemDaRecepcaoNaoForcaFiltro() {
        when(consultaRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());

        service.listar(null, null, null, null, null, PageRequest.of(0, 20), RECEPCAO);

        FiltroAplicado filtro = aplicarFiltroUsado();
        verify(filtro.cb(), never()).equal(any(Path.class), any(Object.class));
    }

    private record FiltroAplicado(CriteriaBuilder cb, Path<?> idDoPaciente, Path<?> idDoMedico) {
    }

    /** Captura a Specification passada ao repositório e a aplica sobre mocks da Criteria API. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private FiltroAplicado aplicarFiltroUsado() {
        ArgumentCaptor<Specification<Consulta>> captor = ArgumentCaptor.forClass(Specification.class);
        verify(consultaRepository).findAll(captor.capture(), any(Pageable.class));

        Root root = mock(Root.class);
        Path pacientePath = mock(Path.class);
        Path medicoPath = mock(Path.class);
        Path idDoPaciente = mock(Path.class);
        Path idDoMedico = mock(Path.class);
        lenient().when(root.get("paciente")).thenReturn(pacientePath);
        lenient().when(root.get("medico")).thenReturn(medicoPath);
        lenient().when(pacientePath.get("id")).thenReturn(idDoPaciente);
        lenient().when(medicoPath.get("id")).thenReturn(idDoMedico);
        CriteriaBuilder cb = mock(CriteriaBuilder.class);

        captor.getValue().toPredicate(root, mock(CriteriaQuery.class), cb);
        return new FiltroAplicado(cb, idDoPaciente, idDoMedico);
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
