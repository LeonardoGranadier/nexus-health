package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.DiaDaSemana;
import com.exemplo.agendamento.domain.Disponibilidade;
import com.exemplo.agendamento.domain.Especialidade;
import com.exemplo.agendamento.domain.HorarioAtendimento;
import com.exemplo.agendamento.domain.IntervaloAtendimento;
import com.exemplo.agendamento.domain.IntervaloOcupado;
import com.exemplo.agendamento.domain.Medico;
import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.TipoIntervalo;
import com.exemplo.agendamento.dto.AgendaSemanalRequest;
import com.exemplo.agendamento.dto.AgendaSemanalResponse;
import com.exemplo.agendamento.dto.HorariosDisponiveisResponse;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.ConsultaRepository;
import com.exemplo.agendamento.repository.HorarioAtendimentoRepository;
import com.exemplo.agendamento.repository.IntervaloAtendimentoRepository;
import com.exemplo.agendamento.repository.MedicoRepository;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DisponibilidadeServiceTest {

    /** Quinta-feira, 10/01/2030 09:00 em São Paulo. */
    private static final Instant AGORA = Instant.parse("2030-01-10T12:00:00Z");
    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    /** Terça-feira. */
    private static final LocalDate TERCA = LocalDate.of(2030, 1, 15);
    private static final UsuarioLogado RECEPCAO =
            new UsuarioLogado(100L, Papel.RECEPCAO, null, null, UUID.randomUUID());
    private static final UsuarioLogado PROPRIO_MEDICO =
            new UsuarioLogado(301L, Papel.MEDICO, null, 2L, UUID.randomUUID());
    private static final UsuarioLogado OUTRO_MEDICO =
            new UsuarioLogado(302L, Papel.MEDICO, null, 9L, UUID.randomUUID());
    private static final UsuarioLogado PACIENTE =
            new UsuarioLogado(201L, Papel.PACIENTE, 1L, null, UUID.randomUUID());

    @Mock
    private MedicoRepository medicoRepository;
    @Mock
    private HorarioAtendimentoRepository horarioRepository;
    @Mock
    private IntervaloAtendimentoRepository intervaloRepository;
    @Mock
    private ConsultaRepository consultaRepository;
    @Mock
    private CarregadorDeDisponibilidade carregador;

    private DisponibilidadeService service;
    private Medico medico;

    @BeforeEach
    void setUp() {
        service = new DisponibilidadeService(medicoRepository, horarioRepository, intervaloRepository,
                consultaRepository, carregador, Clock.fixed(AGORA, ZoneOffset.UTC), ZONA);
        medico = new Medico("Médico Fictício", "1234/SP", Especialidade.CLINICA_GERAL, "m@exemplo.com", AGORA);
        ReflectionTestUtils.setField(medico, "id", 2L);
    }

    private static AgendaSemanalRequest agendaDeTerca() {
        return new AgendaSemanalRequest(
                List.of(new AgendaSemanalRequest.Periodo(DiaDaSemana.TERCA, LocalTime.of(8, 0), LocalTime.of(12, 0))),
                List.of(new AgendaSemanalRequest.Intervalo(DiaDaSemana.TERCA, TipoIntervalo.DESCANSO,
                        LocalTime.of(10, 0), LocalTime.of(10, 30))));
    }

    private static Disponibilidade disponibilidadeDeTerca() {
        return new Disponibilidade(ZONA,
                List.of(new HorarioAtendimento(2L, DiaDaSemana.TERCA, LocalTime.of(8, 0), LocalTime.of(10, 0))),
                List.of(), List.of(), Map.of());
    }

    // ---------- definirAgenda ----------

    @Test
    void definirAgendaTravaOMedicoSubstituiTudoELigaAAgenda() {
        when(medicoRepository.findByIdParaAtualizacao(2L)).thenReturn(Optional.of(medico));
        when(consultaRepository.findAgendadasFuturasDoMedico(2L, AGORA)).thenReturn(List.of());

        AgendaSemanalResponse resposta = service.definirAgenda(2L, agendaDeTerca(), RECEPCAO);

        assertThat(medico.isAgendaConfigurada()).isTrue();
        assertThat(resposta.medicoId()).isEqualTo(2L);
        assertThat(resposta.agendaConfigurada()).isTrue();
        assertThat(resposta.fusoHorario()).isEqualTo("America/Sao_Paulo");
        assertThat(resposta.horarios()).containsExactly(
                new AgendaSemanalResponse.Periodo(DiaDaSemana.TERCA, LocalTime.of(8, 0), LocalTime.of(12, 0)));
        assertThat(resposta.intervalos()).containsExactly(new AgendaSemanalResponse.Intervalo(
                DiaDaSemana.TERCA, TipoIntervalo.DESCANSO, LocalTime.of(10, 0), LocalTime.of(10, 30)));
        assertThat(resposta.consultasForaDaDisponibilidade()).isEmpty();

        InOrder ordem = inOrder(medicoRepository, intervaloRepository, horarioRepository);
        ordem.verify(medicoRepository).findByIdParaAtualizacao(2L);
        ordem.verify(intervaloRepository).removerDoMedico(2L);
        ordem.verify(horarioRepository).removerDoMedico(2L);
        ordem.verify(horarioRepository).saveAll(anyList());
        ordem.verify(intervaloRepository).saveAll(anyList());
        ordem.verify(medicoRepository).flush();
        verifyNoInteractions(carregador);
    }

    @Test
    void definirAgendaDevolveConsultasFuturasQueFicaramForaDaNovaAgenda() {
        when(medicoRepository.findByIdParaAtualizacao(2L)).thenReturn(Optional.of(medico));
        // 09:00 local cabe na agenda; 14:00 local não
        IntervaloOcupado dentro = new IntervaloOcupado(7L, Instant.parse("2030-01-15T12:00:00Z"),
                Instant.parse("2030-01-15T12:30:00Z"));
        IntervaloOcupado fora = new IntervaloOcupado(8L, Instant.parse("2030-01-15T17:00:00Z"),
                Instant.parse("2030-01-15T17:30:00Z"));
        when(consultaRepository.findAgendadasFuturasDoMedico(2L, AGORA)).thenReturn(List.of(dentro, fora));
        when(carregador.carregar(2L, dentro.inicio(), fora.fim())).thenReturn(disponibilidadeDeTerca());

        AgendaSemanalResponse resposta = service.definirAgenda(2L, agendaDeTerca(), PROPRIO_MEDICO);

        assertThat(resposta.consultasForaDaDisponibilidade()).containsExactly(8L);
    }

    @Test
    void definirAgendaInvalidaNaoTocaNoBanco() {
        AgendaSemanalRequest invalida = new AgendaSemanalRequest(
                List.of(new AgendaSemanalRequest.Periodo(DiaDaSemana.TERCA, LocalTime.of(12, 0), LocalTime.of(8, 0))),
                List.of());

        assertThatThrownBy(() -> service.definirAgenda(2L, invalida, RECEPCAO))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("deve terminar depois de começar");

        verifyNoInteractions(medicoRepository, horarioRepository, intervaloRepository, consultaRepository,
                carregador);
        assertThat(medico.isAgendaConfigurada()).isFalse();
    }

    @Test
    void definirAgendaDeMedicoInexistenteRetorna404SemApagarNada() {
        when(medicoRepository.findByIdParaAtualizacao(2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.definirAgenda(2L, agendaDeTerca(), RECEPCAO))
                .isInstanceOf(RecursoNaoEncontradoException.class);

        verifyNoInteractions(horarioRepository, intervaloRepository);
    }

    @Test
    void agendaVaziaEhAceitaELigaARegra() {
        when(medicoRepository.findByIdParaAtualizacao(2L)).thenReturn(Optional.of(medico));
        when(consultaRepository.findAgendadasFuturasDoMedico(2L, AGORA)).thenReturn(List.of());

        AgendaSemanalResponse resposta = service.definirAgenda(2L, new AgendaSemanalRequest(List.of(), List.of()),
                RECEPCAO);

        assertThat(resposta.agendaConfigurada()).isTrue();
        assertThat(resposta.horarios()).isEmpty();
    }

    @Test
    void outroMedicoEPacienteNaoGerenciamAAgenda() {
        assertThatThrownBy(() -> service.definirAgenda(2L, agendaDeTerca(), OUTRO_MEDICO))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.buscarAgenda(2L, OUTRO_MEDICO))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.definirAgenda(2L, agendaDeTerca(), PACIENTE))
                .isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(medicoRepository, horarioRepository, intervaloRepository);
    }

    // ---------- buscarAgenda ----------

    @Test
    void buscarAgendaNaoConfiguradaNaoConsultaConsultas() {
        when(medicoRepository.findById(2L)).thenReturn(Optional.of(medico));
        when(horarioRepository.findByMedicoId(2L)).thenReturn(List.of());
        when(intervaloRepository.findByMedicoId(2L)).thenReturn(List.of());

        AgendaSemanalResponse resposta = service.buscarAgenda(2L, PROPRIO_MEDICO);

        assertThat(resposta.agendaConfigurada()).isFalse();
        assertThat(resposta.consultasForaDaDisponibilidade()).isEmpty();
        verifyNoInteractions(consultaRepository, carregador);
    }

    @Test
    void buscarAgendaOrdenaPorDiaEHora() {
        when(medicoRepository.findById(2L)).thenReturn(Optional.of(medico));
        when(horarioRepository.findByMedicoId(2L)).thenReturn(List.of(
                new HorarioAtendimento(2L, DiaDaSemana.TERCA, LocalTime.of(14, 0), LocalTime.of(18, 0)),
                new HorarioAtendimento(2L, DiaDaSemana.SEGUNDA, LocalTime.of(8, 0), LocalTime.of(12, 0)),
                new HorarioAtendimento(2L, DiaDaSemana.TERCA, LocalTime.of(8, 0), LocalTime.of(12, 0))));
        when(intervaloRepository.findByMedicoId(2L)).thenReturn(List.of(
                new IntervaloAtendimento(2L, DiaDaSemana.TERCA, LocalTime.of(10, 0), LocalTime.of(10, 15),
                        TipoIntervalo.DESCANSO)));

        AgendaSemanalResponse resposta = service.buscarAgenda(2L, RECEPCAO);

        assertThat(resposta.horarios()).extracting(AgendaSemanalResponse.Periodo::diaSemana,
                        AgendaSemanalResponse.Periodo::inicio)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(DiaDaSemana.SEGUNDA, LocalTime.of(8, 0)),
                        org.assertj.core.groups.Tuple.tuple(DiaDaSemana.TERCA, LocalTime.of(8, 0)),
                        org.assertj.core.groups.Tuple.tuple(DiaDaSemana.TERCA, LocalTime.of(14, 0)));
        assertThat(resposta.intervalos()).hasSize(1);
    }

    @Test
    void buscarAgendaDeMedicoInexistenteRetorna404() {
        when(medicoRepository.findById(2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.buscarAgenda(2L, RECEPCAO))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    // ---------- horariosDisponiveis ----------

    @Test
    void horariosDisponiveisDescartaOcupadosEDevolveNoFuso() {
        medico.configurarAgenda();
        when(medicoRepository.findById(2L)).thenReturn(Optional.of(medico));
        Instant inicioDoDia = Instant.parse("2030-01-15T03:00:00Z");
        Instant fimDoDia = Instant.parse("2030-01-16T03:00:00Z");
        when(carregador.carregar(2L, inicioDoDia, fimDoDia)).thenReturn(disponibilidadeDeTerca());
        // 08:30 local ocupado
        when(consultaRepository.findAgendadasDoMedico(2L, inicioDoDia, fimDoDia)).thenReturn(List.of(
                new IntervaloOcupado(7L, Instant.parse("2030-01-15T11:30:00Z"), Instant.parse("2030-01-15T12:00:00Z"))));

        HorariosDisponiveisResponse resposta = service.horariosDisponiveis(2L, TERCA, TERCA);

        assertThat(resposta.medicoId()).isEqualTo(2L);
        assertThat(resposta.de()).isEqualTo(TERCA);
        assertThat(resposta.ate()).isEqualTo(TERCA);
        assertThat(resposta.fusoHorario()).isEqualTo("America/Sao_Paulo");
        assertThat(resposta.duracaoMinutos()).isEqualTo(30);
        assertThat(resposta.horarios()).containsExactly(
                new HorariosDisponiveisResponse.Horario(OffsetDateTime.parse("2030-01-15T08:00:00-03:00"),
                        OffsetDateTime.parse("2030-01-15T08:30:00-03:00")),
                new HorariosDisponiveisResponse.Horario(OffsetDateTime.parse("2030-01-15T09:00:00-03:00"),
                        OffsetDateTime.parse("2030-01-15T09:30:00-03:00")),
                new HorariosDisponiveisResponse.Horario(OffsetDateTime.parse("2030-01-15T09:30:00-03:00"),
                        OffsetDateTime.parse("2030-01-15T10:00:00-03:00")));
    }

    @Test
    void ateAnteriorADeRetorna422SemConsultarOBanco() {
        assertThatThrownBy(() -> service.horariosDisponiveis(2L, TERCA, TERCA.minusDays(1)))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("O parâmetro 'ate' não pode ser anterior a 'de'");
        verifyNoInteractions(medicoRepository, carregador, consultaRepository);
    }

    @Test
    void periodoDe32DiasOuMaisRetorna422() {
        // de 15/01 a 15/02: 31 dias de diferença, 32 dias inclusive
        assertThatThrownBy(() -> service.horariosDisponiveis(2L, TERCA, TERCA.plusDays(31)))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("no máximo 31 dias");
        verifyNoInteractions(medicoRepository);
    }

    @Test
    void periodoDe31DiasInclusiveEhAceito() {
        medico.configurarAgenda();
        when(medicoRepository.findById(2L)).thenReturn(Optional.of(medico));
        when(carregador.carregar(any(), any(), any())).thenReturn(disponibilidadeDeTerca());
        when(consultaRepository.findAgendadasDoMedico(any(), any(), any())).thenReturn(List.of());

        assertThatCode(() -> service.horariosDisponiveis(2L, TERCA, TERCA.plusDays(30))).doesNotThrowAnyException();
    }

    @Test
    void medicoSemAgendaConfiguradaRetorna422() {
        when(medicoRepository.findById(2L)).thenReturn(Optional.of(medico));

        assertThatThrownBy(() -> service.horariosDisponiveis(2L, TERCA, TERCA))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("O médico ainda não tem agenda de disponibilidade configurada");
        verifyNoInteractions(carregador);
        verify(consultaRepository, never()).findAgendadasDoMedico(any(), any(), any());
    }

    @Test
    void medicoInexistenteRetorna404() {
        when(medicoRepository.findById(2L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.horariosDisponiveis(2L, TERCA, TERCA))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }
}
