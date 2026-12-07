package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Atendimento;
import com.exemplo.agendamento.domain.Consulta;
import com.exemplo.agendamento.domain.Especialidade;
import com.exemplo.agendamento.domain.HistoricoStatusAtendimento;
import com.exemplo.agendamento.domain.Medico;
import com.exemplo.agendamento.domain.Paciente;
import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.Responsavel;
import com.exemplo.agendamento.domain.StatusAtendimento;
import com.exemplo.agendamento.dto.AtendimentoResponse;
import com.exemplo.agendamento.dto.CancelarAtendimentoRequest;
import com.exemplo.agendamento.dto.FilaResponse;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.AtendimentoRepository;
import com.exemplo.agendamento.repository.ConsultaRepository;
import com.exemplo.agendamento.repository.HistoricoStatusAtendimentoRepository;
import com.exemplo.agendamento.repository.MedicoRepository;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AtendimentoServiceTest {

    /** 10:00 em São Paulo. */
    private static final Instant AGORA = Instant.parse("2030-01-10T13:00:00Z");
    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final Long CONSULTA_ID = 10L;
    private static final Long ATENDIMENTO_ID = 50L;
    private static final Long MEDICO_ID = 2L;
    private static final UsuarioLogado RECEPCAO =
            new UsuarioLogado(100L, Papel.RECEPCAO, null, null, UUID.randomUUID());
    private static final UsuarioLogado MEDICO_DA_FILA =
            new UsuarioLogado(301L, Papel.MEDICO, null, MEDICO_ID, UUID.randomUUID());
    private static final UsuarioLogado OUTRO_MEDICO =
            new UsuarioLogado(302L, Papel.MEDICO, null, 9L, UUID.randomUUID());
    private static final UsuarioLogado PACIENTE =
            new UsuarioLogado(201L, Papel.PACIENTE, 1L, null, UUID.randomUUID());

    @Mock
    private AtendimentoRepository atendimentoRepository;
    @Mock
    private HistoricoStatusAtendimentoRepository historicoRepository;
    @Mock
    private ConsultaRepository consultaRepository;
    @Mock
    private MedicoRepository medicoRepository;
    @Mock
    private AuditoriaPacienteService auditoria;
    @Mock
    private NotificacaoOutboxService notificacoes;

    private AtendimentoService service;
    private Paciente paciente;
    private Medico medico;

    @BeforeEach
    void setUp() {
        service = new AtendimentoService(atendimentoRepository, historicoRepository, consultaRepository,
                medicoRepository, Clock.fixed(AGORA, ZoneOffset.UTC), ZONA, auditoria, notificacoes);
        paciente = new Paciente("Paciente Fictício", "52998224725", "p@exemplo.com", null,
                LocalDate.of(1990, 1, 1), AGORA.minus(Duration.ofDays(30)));
        ReflectionTestUtils.setField(paciente, "id", 1L);
        medico = new Medico("Médico Fictício", "1234/SP", Especialidade.CLINICA_GERAL, "m@exemplo.com",
                AGORA.minus(Duration.ofDays(30)));
        ReflectionTestUtils.setField(medico, "id", MEDICO_ID);
    }

    private Consulta consulta(Long id, Instant inicio) {
        Consulta consulta = Consulta.agendar(paciente, medico, inicio, AGORA.minus(Duration.ofDays(7)));
        ReflectionTestUtils.setField(consulta, "id", id);
        return consulta;
    }

    private Atendimento atendimento(Long id, Instant inicioConsulta) {
        Atendimento atendimento = Atendimento.checkin(consulta(id + 1000, inicioConsulta),
                inicioConsulta.minus(Duration.ofMinutes(30)), new Responsavel(100L, Papel.RECEPCAO));
        ReflectionTestUtils.setField(atendimento, "id", id);
        return atendimento;
    }

    private Atendimento atendimentoTravado(StatusAtendimento... caminho) {
        Atendimento atendimento = atendimento(ATENDIMENTO_ID, AGORA.plus(Duration.ofMinutes(15)));
        Responsavel quem = new Responsavel(100L, Papel.RECEPCAO);
        for (StatusAtendimento passo : caminho) {
            switch (passo) {
                case CHAMADO -> atendimento.chamar(AGORA.minusSeconds(60), quem);
                case EM_ATENDIMENTO -> atendimento.iniciar(AGORA.minusSeconds(30), quem);
                default -> throw new IllegalArgumentException(passo.name());
            }
        }
        when(atendimentoRepository.findByIdParaAtualizacao(ATENDIMENTO_ID)).thenReturn(Optional.of(atendimento));
        return atendimento;
    }

    // ---------- check-in ----------

    @Test
    void checkinTravaAConsultaEGravaAtendimentoEHistorico() {
        Consulta consulta = consulta(CONSULTA_ID, AGORA.plus(Duration.ofMinutes(40)));
        when(consultaRepository.findByIdParaAtualizacao(CONSULTA_ID)).thenReturn(Optional.of(consulta));

        AtendimentoResponse resposta = service.checkin(CONSULTA_ID, RECEPCAO);

        assertThat(resposta.status()).isEqualTo(StatusAtendimento.AGUARDANDO);
        assertThat(resposta.consultaId()).isEqualTo(CONSULTA_ID);
        assertThat(resposta.checkinEm().toInstant()).isEqualTo(AGORA);
        assertThat(resposta.checkinEm().getOffset()).isEqualTo(ZoneOffset.ofHours(-3));
        assertThat(resposta.checkinPor().usuarioId()).isEqualTo(100L);
        assertThat(resposta.tempoEsperaMinutos()).isZero();
        assertThat(resposta.duracaoMinutos()).isNull();
        ArgumentCaptor<Atendimento> salvo = ArgumentCaptor.forClass(Atendimento.class);
        verify(atendimentoRepository).save(salvo.capture());
        assertThat(salvo.getValue().getMedicoId()).isEqualTo(MEDICO_ID);
        ArgumentCaptor<HistoricoStatusAtendimento> historico =
                ArgumentCaptor.forClass(HistoricoStatusAtendimento.class);
        verify(historicoRepository).save(historico.capture());
        assertThat(historico.getValue().getStatusAnterior()).isEqualTo(StatusAtendimento.AGENDADO);
        assertThat(historico.getValue().getStatusNovo()).isEqualTo(StatusAtendimento.AGUARDANDO);
    }

    @Test
    void checkinRepetidoRetornaConflito() {
        when(consultaRepository.findByIdParaAtualizacao(CONSULTA_ID))
                .thenReturn(Optional.of(consulta(CONSULTA_ID, AGORA.plus(Duration.ofMinutes(40)))));
        when(atendimentoRepository.existsByConsultaId(CONSULTA_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.checkin(CONSULTA_ID, RECEPCAO))
                .isInstanceOf(ConflitoException.class)
                .hasMessage(AtendimentoService.CHECKIN_JA_REALIZADO);
        verify(atendimentoRepository, never()).save(any());
    }

    @Test
    void checkinForaDaJanelaRetornaRegraDeNegocio() {
        when(consultaRepository.findByIdParaAtualizacao(CONSULTA_ID))
                .thenReturn(Optional.of(consulta(CONSULTA_ID, AGORA.plus(Duration.ofHours(3)))));

        assertThatThrownBy(() -> service.checkin(CONSULTA_ID, RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("1 hora antes");
        verify(atendimentoRepository, never()).save(any());
        verifyNoInteractions(historicoRepository);
    }

    @Test
    void checkinDeConsultaInexistenteRetorna404() {
        when(consultaRepository.findByIdParaAtualizacao(CONSULTA_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.checkin(CONSULTA_ID, RECEPCAO))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    @Test
    void medicoEPacienteNaoFazemCheckin() {
        assertThatThrownBy(() -> service.checkin(CONSULTA_ID, MEDICO_DA_FILA))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.checkin(CONSULTA_ID, PACIENTE))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(consultaRepository, atendimentoRepository, historicoRepository);
    }

    // ---------- transições ----------

    @Test
    void chamarGravaHistoricoComQuemChamou() {
        Atendimento atendimento = atendimentoTravado();

        AtendimentoResponse resposta = service.chamar(ATENDIMENTO_ID, MEDICO_DA_FILA);

        assertThat(resposta.status()).isEqualTo(StatusAtendimento.CHAMADO);
        assertThat(atendimento.getChamadoEm()).isEqualTo(AGORA);
        ArgumentCaptor<HistoricoStatusAtendimento> historico =
                ArgumentCaptor.forClass(HistoricoStatusAtendimento.class);
        verify(historicoRepository).save(historico.capture());
        assertThat(historico.getValue().getAlteradoPorId()).isEqualTo(301L);
        assertThat(historico.getValue().getAlteradoPorPapel()).isEqualTo(Papel.MEDICO);
        verify(atendimentoRepository).flush();
    }

    @Test
    void iniciarComOutroPacienteEmAtendimentoRetornaConflito() {
        atendimentoTravado(StatusAtendimento.CHAMADO);
        when(atendimentoRepository.existsByMedicoIdAndStatusAndIdNot(
                MEDICO_ID, StatusAtendimento.EM_ATENDIMENTO, ATENDIMENTO_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.iniciar(ATENDIMENTO_ID, MEDICO_DA_FILA))
                .isInstanceOf(ConflitoException.class)
                .hasMessage(AtendimentoService.MEDICO_EM_ATENDIMENTO);
        verifyNoInteractions(historicoRepository);
    }

    @Test
    void iniciarSemChamarRetornaRegraDeNegocioAntesDeConsultarOBanco() {
        atendimentoTravado();

        assertThatThrownBy(() -> service.iniciar(ATENDIMENTO_ID, MEDICO_DA_FILA))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("Atendimento com status AGUARDANDO não pode passar para EM_ATENDIMENTO");
        verify(atendimentoRepository, never()).existsByMedicoIdAndStatusAndIdNot(anyLong(), any(), anyLong());
    }

    @Test
    void iniciarEFinalizar() {
        atendimentoTravado(StatusAtendimento.CHAMADO);

        assertThat(service.iniciar(ATENDIMENTO_ID, MEDICO_DA_FILA).status())
                .isEqualTo(StatusAtendimento.EM_ATENDIMENTO);
        AtendimentoResponse finalizado = service.finalizar(ATENDIMENTO_ID, MEDICO_DA_FILA);
        assertThat(finalizado.status()).isEqualTo(StatusAtendimento.FINALIZADO);
        assertThat(finalizado.encerradoEm().toInstant()).isEqualTo(AGORA);
        assertThat(finalizado.duracaoMinutos()).isZero();
    }

    @Test
    void naoComparecimentoDoPacienteChamado() {
        atendimentoTravado(StatusAtendimento.CHAMADO);

        assertThat(service.registrarNaoComparecimento(ATENDIMENTO_ID, RECEPCAO).status())
                .isEqualTo(StatusAtendimento.NAO_COMPARECEU);
    }

    @Test
    void cancelarGuardaMotivoSemEspacos() {
        Atendimento atendimento = atendimentoTravado();

        AtendimentoResponse resposta = service.cancelar(ATENDIMENTO_ID,
                new CancelarAtendimentoRequest("  Paciente desistiu  "), RECEPCAO);

        assertThat(resposta.status()).isEqualTo(StatusAtendimento.CANCELADO);
        assertThat(resposta.motivoCancelamento()).isEqualTo("Paciente desistiu");
        assertThat(atendimento.getMotivoCancelamento()).isEqualTo("Paciente desistiu");
        assertThat(atendimento.getConsulta().isAgendada()).isFalse();
    }

    @Test
    void atendimentoDeOutroMedicoRespondeComoInexistente() {
        atendimentoTravado();

        assertThatThrownBy(() -> service.chamar(ATENDIMENTO_ID, OUTRO_MEDICO))
                .isInstanceOf(RecursoNaoEncontradoException.class);
        verifyNoInteractions(historicoRepository);
    }

    @Test
    void atendimentoInexistenteRetorna404() {
        when(atendimentoRepository.findByIdParaAtualizacao(ATENDIMENTO_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.finalizar(ATENDIMENTO_ID, RECEPCAO))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    @Test
    void buscarAtendimentoDeOutroMedicoRetorna404() {
        Atendimento atendimento = atendimento(ATENDIMENTO_ID, AGORA.plus(Duration.ofMinutes(15)));
        when(atendimentoRepository.findDetalhadoById(ATENDIMENTO_ID)).thenReturn(Optional.of(atendimento));

        assertThat(service.buscar(ATENDIMENTO_ID, MEDICO_DA_FILA).id()).isEqualTo(ATENDIMENTO_ID);
        assertThatThrownBy(() -> service.buscar(ATENDIMENTO_ID, OUTRO_MEDICO))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    // ---------- fila ----------

    @Test
    void filaDoDiaNumeraSoQuemAguarda() {
        Atendimento primeiro = atendimento(1L, AGORA.plus(Duration.ofMinutes(10)));
        primeiro.chamar(AGORA, new Responsavel(100L, Papel.RECEPCAO));
        Atendimento segundo = atendimento(2L, AGORA.plus(Duration.ofMinutes(30)));
        Atendimento terceiro = atendimento(3L, AGORA.plus(Duration.ofMinutes(30)));
        Instant de = Instant.parse("2030-01-10T03:00:00Z");
        Instant ate = Instant.parse("2030-01-11T03:00:00Z");
        when(medicoRepository.existsById(MEDICO_ID)).thenReturn(true);
        when(atendimentoRepository.findFila(MEDICO_ID, de, ate, StatusAtendimento.ATIVOS))
                .thenReturn(List.of(primeiro, segundo, terceiro));

        FilaResponse fila = service.fila(MEDICO_ID, null, false, false, MEDICO_DA_FILA);

        assertThat(fila.data()).isEqualTo(LocalDate.of(2030, 1, 10));
        assertThat(fila.aguardando()).isEqualTo(2);
        assertThat(fila.itens()).extracting(FilaResponse.Item::posicao).containsExactly(null, 1, 2);
        assertThat(fila.itens()).extracting(i -> i.atendimento().id()).containsExactly(1L, 2L, 3L);
        // check-in 30 min antes de cada consulta; espera até o início do atendimento (chamado ainda espera):
        // primeiro: check-in AGORA-20, chamado mas não iniciado = 20; segundo e terceiro: check-in AGORA = 0
        assertThat(fila.itens()).extracting(i -> i.atendimento().tempoEsperaMinutos()).containsExactly(20L, 0L, 0L);
        assertThat(fila.agendados()).isZero();
    }

    @Test
    void filaComAgendadosIntercalaConsultasSemCheckinPeloHorario() {
        Atendimento chamado = atendimento(1L, AGORA.plus(Duration.ofMinutes(10)));
        chamado.chamar(AGORA, new Responsavel(100L, Papel.RECEPCAO));
        Atendimento aguardando = atendimento(2L, AGORA.plus(Duration.ofMinutes(60)));
        Consulta semCheckin = consulta(77L, AGORA.plus(Duration.ofMinutes(30)));
        Instant de = Instant.parse("2030-01-10T03:00:00Z");
        Instant ate = Instant.parse("2030-01-11T03:00:00Z");
        when(medicoRepository.existsById(MEDICO_ID)).thenReturn(true);
        when(atendimentoRepository.findFila(MEDICO_ID, de, ate, StatusAtendimento.ATIVOS))
                .thenReturn(List.of(chamado, aguardando));
        when(atendimentoRepository.findAgendadasSemCheckin(MEDICO_ID, de, ate)).thenReturn(List.of(semCheckin));

        FilaResponse fila = service.fila(MEDICO_ID, null, false, true, RECEPCAO);

        assertThat(fila.itens()).extracting(i -> i.atendimento().status()).containsExactly(
                StatusAtendimento.CHAMADO, StatusAtendimento.AGENDADO, StatusAtendimento.AGUARDANDO);
        assertThat(fila.itens()).extracting(FilaResponse.Item::posicao).containsExactly(null, null, 1);
        AtendimentoResponse agendado = fila.itens().get(1).atendimento();
        assertThat(agendado.id()).isNull();
        assertThat(agendado.consultaId()).isEqualTo(77L);
        assertThat(agendado.checkinEm()).isNull();
        assertThat(agendado.tempoEsperaMinutos()).isNull();
        assertThat(fila.aguardando()).isEqualTo(1);
        assertThat(fila.agendados()).isEqualTo(1);
    }

    // ---------- chamar o próximo ----------

    @Test
    void chamarProximoChamaOPrimeiroQueAguardaNoDia() {
        Atendimento proximo = atendimento(ATENDIMENTO_ID, AGORA.plus(Duration.ofMinutes(20)));
        when(medicoRepository.existsById(MEDICO_ID)).thenReturn(true);
        when(atendimentoRepository.findProximoAguardandoParaChamar(MEDICO_ID,
                Instant.parse("2030-01-10T03:00:00Z"), Instant.parse("2030-01-11T03:00:00Z")))
                .thenReturn(Optional.of(proximo));

        AtendimentoResponse resposta = service.chamarProximo(MEDICO_ID, null, MEDICO_DA_FILA);

        assertThat(resposta.id()).isEqualTo(ATENDIMENTO_ID);
        assertThat(resposta.status()).isEqualTo(StatusAtendimento.CHAMADO);
        assertThat(resposta.tempoEsperaMinutos()).isEqualTo(10L);
        ArgumentCaptor<HistoricoStatusAtendimento> historico =
                ArgumentCaptor.forClass(HistoricoStatusAtendimento.class);
        verify(historicoRepository).save(historico.capture());
        assertThat(historico.getValue().getStatusAnterior()).isEqualTo(StatusAtendimento.AGUARDANDO);
        assertThat(historico.getValue().getAlteradoPorId()).isEqualTo(301L);
    }

    @Test
    void chamarProximoComFilaVaziaRetornaRegraDeNegocio() {
        when(medicoRepository.existsById(MEDICO_ID)).thenReturn(true);
        when(atendimentoRepository.findProximoAguardandoParaChamar(eq(MEDICO_ID), any(), any()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.chamarProximo(MEDICO_ID, LocalDate.of(2030, 1, 10), RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage(AtendimentoService.FILA_VAZIA);
        verifyNoInteractions(historicoRepository);
    }

    @Test
    void chamarProximoNaFilaDeOutroMedicoNegado() {
        assertThatThrownBy(() -> service.chamarProximo(MEDICO_ID, null, OUTRO_MEDICO))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(atendimentoRepository, historicoRepository);
    }

    @Test
    void filaDeOutroDiaComEncerrados() {
        LocalDate dia = LocalDate.of(2030, 2, 1);
        when(medicoRepository.existsById(MEDICO_ID)).thenReturn(true);
        when(atendimentoRepository.findFila(eq(MEDICO_ID), eq(Instant.parse("2030-02-01T03:00:00Z")),
                eq(Instant.parse("2030-02-02T03:00:00Z")), any())).thenReturn(List.of());

        FilaResponse fila = service.fila(MEDICO_ID, dia, true, false, RECEPCAO);

        assertThat(fila.data()).isEqualTo(dia);
        assertThat(fila.itens()).isEmpty();
        verify(atendimentoRepository).findFila(eq(MEDICO_ID), any(), any(),
                eq(java.util.EnumSet.complementOf(java.util.EnumSet.of(StatusAtendimento.AGENDADO))));
        verify(atendimentoRepository, never()).findAgendadasSemCheckin(any(), any(), any());
    }

    @Test
    void filaDeOutroMedicoNegadaEFilaDeMedicoInexistente404() {
        assertThatThrownBy(() -> service.fila(MEDICO_ID, null, false, false, OUTRO_MEDICO))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.fila(MEDICO_ID, null, false, false, PACIENTE))
                .isInstanceOf(AccessDeniedException.class);
        when(medicoRepository.existsById(MEDICO_ID)).thenReturn(false);
        assertThatThrownBy(() -> service.fila(MEDICO_ID, null, false, false, RECEPCAO))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }
}
