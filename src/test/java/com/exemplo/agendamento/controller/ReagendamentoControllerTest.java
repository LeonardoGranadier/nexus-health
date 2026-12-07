package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.StatusConsulta;
import com.exemplo.agendamento.dto.ConsultaResponse;
import com.exemplo.agendamento.dto.HistoricoHorarioResponse;
import com.exemplo.agendamento.dto.ReagendarConsultaRequest;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.ReagendamentoService;
import com.exemplo.agendamento.support.ComUsuario;
import com.exemplo.agendamento.support.SegurancaWebMvc;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;

import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReagendamentoController.class)
@Import(SegurancaWebMvc.class)
@ComUsuario(id = 910, papel = Papel.RECEPCAO)
class ReagendamentoControllerTest {

    private static final String URL = "/api/consultas/5/reagendamento";
    private static final String CORPO = """
            {"novoInicio":"2030-01-16T10:00:00-03:00","motivo":"Paciente pediu outro horário"}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReagendamentoService service;

    private org.springframework.test.web.servlet.ResultActions reagendar(String corpo) throws Exception {
        return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    @Test
    void reagendarRetorna200ComNovoHorario() throws Exception {
        OffsetDateTime inicio = OffsetDateTime.parse("2030-01-16T10:00:00-03:00");
        when(service.reagendar(eq(5L), any(ReagendarConsultaRequest.class), any(UsuarioLogado.class))).thenReturn(new ConsultaResponse(5L,
                new ConsultaResponse.Resumo(1L, "P"), new ConsultaResponse.Resumo(2L, "M"),
                inicio, inicio.plusMinutes(30), StatusConsulta.AGENDADA, null, null, null));

        reagendar(CORPO)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.inicio").value("2030-01-16T10:00:00-03:00"))
                .andExpect(jsonPath("$.fim").value("2030-01-16T10:30:00-03:00"));
    }

    @Test
    void novoInicioObrigatorioEMotivoLimitadoRetornam400SemChamarServico() throws Exception {
        reagendar("{}")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("novoInicio")));
        reagendar("""
                {"novoInicio":"2030-01-16T10:00:00-03:00","motivo":"%s"}""".formatted("x".repeat(256)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("motivo")));
        verifyNoInteractions(service);
    }

    @Test
    void novoInicioComSegundosRetorna400SemChamarServico() throws Exception {
        reagendar("""
                {"novoInicio":"2030-01-16T10:00:30-03:00"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("novoInicio")));
        verifyNoInteractions(service);
    }

    @Test
    void regraDeNegocioRetorna422() throws Exception {
        when(service.reagendar(any(), any(), any()))
                .thenThrow(new RegraDeNegocioException("Não é permitido reagendar uma consulta cancelada"));

        reagendar(CORPO)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Não é permitido reagendar uma consulta cancelada"));
    }

    @Test
    void conflitoRetorna409() throws Exception {
        when(service.reagendar(any(), any(), any()))
                .thenThrow(new ConflitoException("O paciente já possui consulta agendada nesse horário"));

        reagendar(CORPO).andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Conflito"));
    }

    @Test
    void violacaoDeExclusionConstraintNoReagendamentoRetorna409ComMensagemAmigavel() throws Exception {
        when(service.reagendar(any(), any(), any())).thenThrow(new DataIntegrityViolationException("erro",
                new SQLException("conflicting key value violates exclusion constraint \"ex_consultas_medico_sem_sobreposicao\"")));

        reagendar(CORPO)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("O médico já possui consulta agendada nesse horário"));
    }

    @Test
    void conflitoDeVersaoRetorna409() throws Exception {
        when(service.reagendar(any(), any(), any())).thenThrow(new OptimisticLockingFailureException("versão"));

        reagendar(CORPO).andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflito de concorrência"));
    }

    @Test
    void consultaInexistenteRetorna404() throws Exception {
        when(service.reagendar(any(), any(), any())).thenThrow(new RecursoNaoEncontradoException("Consulta", 5L));

        reagendar(CORPO).andExpect(status().isNotFound());
    }

    @Test
    void historicoRetornaListaDeHorariosAnteriores() throws Exception {
        OffsetDateTime anterior = OffsetDateTime.parse("2030-01-15T14:00:00-03:00");
        OffsetDateTime novo = OffsetDateTime.parse("2030-01-16T10:00:00-03:00");
        when(service.historico(eq(5L), any(UsuarioLogado.class))).thenReturn(List.of(new HistoricoHorarioResponse(1L, anterior,
                anterior.plusMinutes(30), novo, novo.plusMinutes(30), "Viagem", anterior.minusDays(1), null)));

        mockMvc.perform(get("/api/consultas/5/historico-horarios"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].inicioAnterior").value("2030-01-15T14:00:00-03:00"))
                .andExpect(jsonPath("$[0].inicioNovo").value("2030-01-16T10:00:00-03:00"))
                .andExpect(jsonPath("$[0].motivo").value("Viagem"));
    }
}
