package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.domain.DiaDaSemana;
import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.TipoBloqueio;
import com.exemplo.agendamento.domain.TipoIntervalo;
import com.exemplo.agendamento.dto.AgendaSemanalRequest;
import com.exemplo.agendamento.dto.AgendaSemanalResponse;
import com.exemplo.agendamento.dto.BloqueioRequest;
import com.exemplo.agendamento.dto.BloqueioResponse;
import com.exemplo.agendamento.dto.FeriadoRequest;
import com.exemplo.agendamento.dto.FeriadoResponse;
import com.exemplo.agendamento.dto.FeriasRequest;
import com.exemplo.agendamento.dto.HorariosDisponiveisResponse;
import com.exemplo.agendamento.dto.ResponsavelResponse;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.ConsultasAfetadasException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.BloqueioAgendaService;
import com.exemplo.agendamento.service.DisponibilidadeService;
import com.exemplo.agendamento.service.FeriadoService;
import com.exemplo.agendamento.support.ComUsuario;
import com.exemplo.agendamento.support.SegurancaWebMvc;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Disponibilidade, bloqueios/férias e feriados: contrato HTTP e regras de acesso por papel. */
@WebMvcTest({DisponibilidadeController.class, BloqueioAgendaController.class, FeriadoController.class})
@Import(SegurancaWebMvc.class)
@ComUsuario(id = 910, papel = Papel.RECEPCAO)
class DisponibilidadeControllerTest {

    private static final String AGENDA = "/api/medicos/2/agenda-semanal";
    private static final String BLOQUEIOS = "/api/medicos/2/bloqueios";
    private static final String FERIAS = "/api/medicos/2/ferias";
    private static final String HORARIOS = "/api/medicos/2/horarios-disponiveis?de=2030-01-15&ate=2030-01-15";
    private static final String FERIADOS = "/api/feriados";

    private static final String CORPO_AGENDA = """
            {"horarios":[{"diaSemana":"SEGUNDA","inicio":"08:00","fim":"12:00"}],
             "intervalos":[{"diaSemana":"SEGUNDA","tipo":"DESCANSO","inicio":"10:00","fim":"10:15"}]}""";
    private static final String CORPO_BLOQUEIO = """
            {"inicio":"2030-01-15T14:00:00-03:00","fim":"2030-01-15T18:00:00-03:00","motivo":"Congresso médico"}""";
    private static final String CORPO_FERIAS = """
            {"dataInicio":"2030-07-01","dataFim":"2030-07-15","motivo":"Férias de julho"}""";
    private static final String CORPO_FERIADO = """
            {"data":"2030-12-25","descricao":"Natal"}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DisponibilidadeService disponibilidadeService;
    @MockitoBean
    private BloqueioAgendaService bloqueioService;
    @MockitoBean
    private FeriadoService feriadoService;

    private ResultActions enviar(MockHttpServletRequestBuilder requisicao, String corpo) throws Exception {
        return mockMvc.perform(requisicao.contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    private static AgendaSemanalResponse agenda(List<Long> foraDaDisponibilidade) {
        return new AgendaSemanalResponse(2L, true, "America/Sao_Paulo",
                List.of(new AgendaSemanalResponse.Periodo(DiaDaSemana.SEGUNDA, LocalTime.of(8, 0), LocalTime.of(12, 0))),
                List.of(new AgendaSemanalResponse.Intervalo(DiaDaSemana.SEGUNDA, TipoIntervalo.DESCANSO,
                        LocalTime.of(10, 0), LocalTime.of(10, 15))),
                foraDaDisponibilidade);
    }

    private static BloqueioResponse bloqueio(TipoBloqueio tipo, String inicio, String fim) {
        return new BloqueioResponse(50L, 2L, tipo, OffsetDateTime.parse(inicio), OffsetDateTime.parse(fim),
                "Congresso médico", OffsetDateTime.parse("2030-01-10T09:00:00-03:00"),
                new ResponsavelResponse(910L, Papel.RECEPCAO));
    }

    // ---------- agenda semanal ----------

    @Test
    void buscarAgendaRetorna200ComHorasEmHorasEMinutos() throws Exception {
        when(disponibilidadeService.buscarAgenda(eq(2L), any(UsuarioLogado.class))).thenReturn(agenda(List.of()));

        mockMvc.perform(get(AGENDA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.medicoId").value(2))
                .andExpect(jsonPath("$.agendaConfigurada").value(true))
                .andExpect(jsonPath("$.fusoHorario").value("America/Sao_Paulo"))
                .andExpect(jsonPath("$.horarios[0].diaSemana").value("SEGUNDA"))
                .andExpect(jsonPath("$.horarios[0].inicio").value("08:00"))
                .andExpect(jsonPath("$.horarios[0].fim").value("12:00"))
                .andExpect(jsonPath("$.intervalos[0].tipo").value("DESCANSO"))
                .andExpect(jsonPath("$.intervalos[0].inicio").value("10:00"))
                .andExpect(jsonPath("$.intervalos[0].fim").value("10:15"));
    }

    @Test
    void definirAgendaRetorna200ComConsultasForaDaDisponibilidade() throws Exception {
        when(disponibilidadeService.definirAgenda(eq(2L), any(AgendaSemanalRequest.class), any(UsuarioLogado.class)))
                .thenReturn(agenda(List.of(7L, 8L)));

        enviar(put(AGENDA), CORPO_AGENDA)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.horarios[0].inicio").value("08:00"))
                .andExpect(jsonPath("$.consultasForaDaDisponibilidade[0]").value(7))
                .andExpect(jsonPath("$.consultasForaDaDisponibilidade[1]").value(8));

        verify(disponibilidadeService).definirAgenda(eq(2L), eq(new AgendaSemanalRequest(
                List.of(new AgendaSemanalRequest.Periodo(DiaDaSemana.SEGUNDA, LocalTime.of(8, 0), LocalTime.of(12, 0))),
                List.of(new AgendaSemanalRequest.Intervalo(DiaDaSemana.SEGUNDA, TipoIntervalo.DESCANSO,
                        LocalTime.of(10, 0), LocalTime.of(10, 15))))), any(UsuarioLogado.class));
    }

    @Test
    void agendaSemHorariosRetorna400SemChamarServico() throws Exception {
        enviar(put(AGENDA), """
                {"intervalos":[]}""")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("horarios")));
        verifyNoInteractions(disponibilidadeService);
    }

    @Test
    void agendaInvalidaNoServicoRetorna422() throws Exception {
        when(disponibilidadeService.definirAgenda(any(), any(), any()))
                .thenThrow(new RegraDeNegocioException("Os horários de atendimento de segunda-feira se sobrepõem"));

        enviar(put(AGENDA), CORPO_AGENDA)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Regra de negócio violada"))
                .andExpect(jsonPath("$.detail").value("Os horários de atendimento de segunda-feira se sobrepõem"));
    }

    // ---------- horários disponíveis ----------

    @Test
    @ComUsuario(id = 920, papel = Papel.PACIENTE, pacienteId = 1)
    void pacienteConsultaHorariosDisponiveis() throws Exception {
        LocalDate dia = LocalDate.of(2030, 1, 15);
        when(disponibilidadeService.horariosDisponiveis(2L, dia, dia)).thenReturn(new HorariosDisponiveisResponse(
                2L, dia, dia, "America/Sao_Paulo", 30, List.of(new HorariosDisponiveisResponse.Horario(
                OffsetDateTime.parse("2030-01-15T08:00:00-03:00"), OffsetDateTime.parse("2030-01-15T08:30:00-03:00")))));

        mockMvc.perform(get(HORARIOS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.medicoId").value(2))
                .andExpect(jsonPath("$.de").value("2030-01-15"))
                .andExpect(jsonPath("$.ate").value("2030-01-15"))
                .andExpect(jsonPath("$.fusoHorario").value("America/Sao_Paulo"))
                .andExpect(jsonPath("$.duracaoMinutos").value(30))
                .andExpect(jsonPath("$.horarios.length()").value(1))
                .andExpect(jsonPath("$.horarios[0].inicio").value("2030-01-15T08:00:00-03:00"))
                .andExpect(jsonPath("$.horarios[0].fim").value("2030-01-15T08:30:00-03:00"));
    }

    @Test
    void medicoSemAgendaConfiguradaRetorna422() throws Exception {
        when(disponibilidadeService.horariosDisponiveis(any(), any(), any()))
                .thenThrow(new RegraDeNegocioException("O médico ainda não tem agenda de disponibilidade configurada"));

        mockMvc.perform(get(HORARIOS))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("O médico ainda não tem agenda de disponibilidade configurada"));
    }

    // ---------- bloqueios e férias ----------

    @Test
    void bloquearRetorna201ComLocation() throws Exception {
        when(bloqueioService.bloquear(eq(2L), any(BloqueioRequest.class), any(UsuarioLogado.class)))
                .thenReturn(bloqueio(TipoBloqueio.BLOQUEIO, "2030-01-15T14:00:00-03:00", "2030-01-15T18:00:00-03:00"));

        enviar(post(BLOQUEIOS), CORPO_BLOQUEIO)
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/api/medicos/2/bloqueios/50"))
                .andExpect(jsonPath("$.id").value(50))
                .andExpect(jsonPath("$.tipo").value("BLOQUEIO"))
                .andExpect(jsonPath("$.inicio").value("2030-01-15T14:00:00-03:00"))
                .andExpect(jsonPath("$.fim").value("2030-01-15T18:00:00-03:00"))
                .andExpect(jsonPath("$.motivo").value("Congresso médico"))
                .andExpect(jsonPath("$.criadoPor.usuarioId").value(910))
                .andExpect(jsonPath("$.criadoPor.papel").value("RECEPCAO"));
    }

    @Test
    void bloqueioComSegundosOuSemFimRetorna400SemChamarServico() throws Exception {
        enviar(post(BLOQUEIOS), """
                {"inicio":"2030-01-15T14:00:30-03:00","fim":"2030-01-15T18:00:00-03:00"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Dados inválidos"))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("inicio")));
        enviar(post(BLOQUEIOS), """
                {"inicio":"2030-01-15T14:00:00-03:00"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("fim")));
        verifyNoInteractions(bloqueioService);
    }

    @Test
    void bloqueioQueCruzaConsultasRetorna409ComOsIds() throws Exception {
        when(bloqueioService.bloquear(any(), any(), any())).thenThrow(new ConsultasAfetadasException(
                "O período cruza consultas já agendadas", List.of(7L, 8L)));

        enviar(post(BLOQUEIOS), CORPO_BLOQUEIO)
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Conflito"))
                .andExpect(jsonPath("$.detail").value("O período cruza consultas já agendadas"))
                .andExpect(jsonPath("$.consultas.length()").value(2))
                .andExpect(jsonPath("$.consultas[0]").value(7))
                .andExpect(jsonPath("$.consultas[1]").value(8));
    }

    @Test
    void feriasRetornam201() throws Exception {
        when(bloqueioService.registrarFerias(eq(2L), any(FeriasRequest.class), any(UsuarioLogado.class)))
                .thenReturn(bloqueio(TipoBloqueio.FERIAS, "2030-07-01T00:00:00-03:00", "2030-07-16T00:00:00-03:00"));

        enviar(post(FERIAS), CORPO_FERIAS)
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/api/medicos/2/bloqueios/50"))
                .andExpect(jsonPath("$.tipo").value("FERIAS"))
                .andExpect(jsonPath("$.inicio").value("2030-07-01T00:00:00-03:00"))
                .andExpect(jsonPath("$.fim").value("2030-07-16T00:00:00-03:00"));

        verify(bloqueioService).registrarFerias(eq(2L), eq(new FeriasRequest(LocalDate.of(2030, 7, 1),
                LocalDate.of(2030, 7, 15), "Férias de julho")), any(UsuarioLogado.class));
    }

    @Test
    void feriasSemDatasRetornam400SemChamarServico() throws Exception {
        enviar(post(FERIAS), "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("dataInicio")))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("dataFim")));
        verifyNoInteractions(bloqueioService);
    }

    @Test
    void feriasComRegraVioladaRetornam422() throws Exception {
        when(bloqueioService.registrarFerias(any(), any(), any()))
                .thenThrow(new RegraDeNegocioException("O período pode ter no máximo 366 dias"));

        enviar(post(FERIAS), CORPO_FERIAS)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Regra de negócio violada"))
                .andExpect(jsonPath("$.detail").value("O período pode ter no máximo 366 dias"));
    }

    @Test
    void listarERemoverBloqueios() throws Exception {
        when(bloqueioService.listar(eq(2L), eq(LocalDate.of(2030, 1, 1)), eq(null), any(UsuarioLogado.class)))
                .thenReturn(List.of(bloqueio(TipoBloqueio.BLOQUEIO, "2030-01-15T14:00:00-03:00",
                        "2030-01-15T18:00:00-03:00")));

        mockMvc.perform(get(BLOQUEIOS + "?de=2030-01-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(50));
        mockMvc.perform(delete(BLOQUEIOS + "/50"))
                .andExpect(status().isNoContent());

        verify(bloqueioService).remover(eq(2L), eq(50L), any(UsuarioLogado.class));
    }

    @Test
    @ComUsuario(id = 920, papel = Papel.PACIENTE, pacienteId = 1)
    void pacienteNaoGerenciaAgendaBloqueiosNemFerias() throws Exception {
        enviar(put(AGENDA), CORPO_AGENDA)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Acesso negado"));
        enviar(post(BLOQUEIOS), CORPO_BLOQUEIO).andExpect(status().isForbidden());
        enviar(post(FERIAS), CORPO_FERIAS).andExpect(status().isForbidden());
        mockMvc.perform(get(AGENDA)).andExpect(status().isForbidden());
        mockMvc.perform(delete(BLOQUEIOS + "/50")).andExpect(status().isForbidden());

        verifyNoInteractions(disponibilidadeService, bloqueioService);
    }

    @Test
    @ComUsuario(id = 930, papel = Papel.MEDICO, medicoId = 9)
    void agendaDeOutroMedicoRetorna403DoServico() throws Exception {
        when(bloqueioService.bloquear(any(), any(), any()))
                .thenThrow(new org.springframework.security.access.AccessDeniedException("Agenda de outro médico"));

        enviar(post(BLOQUEIOS), CORPO_BLOQUEIO)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Acesso negado"));
    }

    // ---------- feriados ----------

    @Test
    @ComUsuario(id = 900, papel = Papel.ADMIN)
    void adminCadastraFeriadoERecebeConsultasAfetadas() throws Exception {
        when(feriadoService.cadastrar(new FeriadoRequest(LocalDate.of(2030, 12, 25), "Natal")))
                .thenReturn(new FeriadoResponse(70L, LocalDate.of(2030, 12, 25), "Natal", List.of(7L)));

        enviar(post(FERIADOS), CORPO_FERIADO)
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/api/feriados/70"))
                .andExpect(jsonPath("$.id").value(70))
                .andExpect(jsonPath("$.data").value("2030-12-25"))
                .andExpect(jsonPath("$.descricao").value("Natal"))
                .andExpect(jsonPath("$.consultasAfetadas[0]").value(7));
    }

    @Test
    @ComUsuario(id = 900, papel = Papel.ADMIN)
    void feriadoSemDescricaoRetorna400EDuplicadoRetorna409() throws Exception {
        enviar(post(FERIADOS), """
                {"data":"2030-12-25","descricao":"  "}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("descricao")));
        verifyNoInteractions(feriadoService);

        when(feriadoService.cadastrar(any())).thenThrow(new ConflitoException("Já existe feriado cadastrado nessa data"));
        enviar(post(FERIADOS), CORPO_FERIADO)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Já existe feriado cadastrado nessa data"));
    }

    @Test
    @ComUsuario(id = 900, papel = Papel.ADMIN)
    void adminRemoveFeriado() throws Exception {
        mockMvc.perform(delete(FERIADOS + "/1")).andExpect(status().isNoContent());
        verify(feriadoService).remover(1L);
    }

    @Test
    @ComUsuario(id = 920, papel = Papel.PACIENTE, pacienteId = 1)
    void pacienteListaFeriadosSemConsultasAfetadas() throws Exception {
        when(feriadoService.listar(null, null))
                .thenReturn(List.of(new FeriadoResponse(70L, LocalDate.of(2030, 12, 25), "Natal", null)));

        mockMvc.perform(get(FERIADOS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].data").value("2030-12-25"))
                .andExpect(jsonPath("$[0].consultasAfetadas").doesNotExist());
    }

    @Test
    void recepcaoNaoCadastraNemRemoveFeriado() throws Exception {
        enviar(post(FERIADOS), CORPO_FERIADO)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Acesso negado"));
        mockMvc.perform(delete(FERIADOS + "/1")).andExpect(status().isForbidden());

        verifyNoInteractions(feriadoService);
    }

    @Test
    @ComUsuario(id = 930, papel = Papel.MEDICO, medicoId = 2)
    void medicoNaoCadastraFeriado() throws Exception {
        enviar(post(FERIADOS), CORPO_FERIADO).andExpect(status().isForbidden());
        verifyNoInteractions(feriadoService);
    }

    // ---------- 401 ----------

    @Test
    @WithAnonymousUser
    void semAutenticacaoRetorna401SemChamarServicos() throws Exception {
        mockMvc.perform(get(HORARIOS))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.title").value("Não autenticado"));
        mockMvc.perform(get(FERIADOS)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(AGENDA)).andExpect(status().isUnauthorized());
        enviar(put(AGENDA), CORPO_AGENDA).andExpect(status().isUnauthorized());
        enviar(post(BLOQUEIOS), CORPO_BLOQUEIO).andExpect(status().isUnauthorized());
        enviar(post(FERIAS), CORPO_FERIAS).andExpect(status().isUnauthorized());
        enviar(post(FERIADOS), CORPO_FERIADO).andExpect(status().isUnauthorized());
        mockMvc.perform(delete(FERIADOS + "/1")).andExpect(status().isUnauthorized());

        verifyNoInteractions(disponibilidadeService, bloqueioService, feriadoService);
    }
}
