package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.StatusConsulta;
import com.exemplo.agendamento.dto.AgendarConsultaRequest;
import com.exemplo.agendamento.dto.ConsultaResponse;
import com.exemplo.agendamento.dto.CancelarConsultaRequest;
import com.exemplo.agendamento.dto.ResponsavelResponse;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.ConsultaService;
import com.exemplo.agendamento.support.ComUsuario;
import com.exemplo.agendamento.support.SegurancaWebMvc;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.CannotCreateTransactionException;

import java.sql.SQLException;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ConsultaController.class)
@Import(SegurancaWebMvc.class)
@ComUsuario(id = 910, papel = Papel.RECEPCAO)
class ConsultaControllerTest {

    private static final String CORPO = """
            {"pacienteId":1,"medicoId":2,"inicio":"2030-01-15T14:00:00-03:00"}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ConsultaService service;

    @Test
    void agendarRetorna201ComLocation() throws Exception {
        OffsetDateTime inicio = OffsetDateTime.parse("2030-01-15T14:00:00-03:00");
        when(service.agendar(any(AgendarConsultaRequest.class), any(UsuarioLogado.class))).thenReturn(new ConsultaResponse(5L,
                new ConsultaResponse.Resumo(1L, "P"), new ConsultaResponse.Resumo(2L, "M"),
                inicio, inicio.plusMinutes(30), StatusConsulta.AGENDADA, null, null, null));

        mockMvc.perform(post("/api/consultas").contentType(MediaType.APPLICATION_JSON).content(CORPO))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/consultas/5"))
                .andExpect(jsonPath("$.fim").value("2030-01-15T14:30:00-03:00"));
    }

    @Test
    void camposObrigatoriosRetornam400SemChamarServico() throws Exception {
        mockMvc.perform(post("/api/consultas").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("pacienteId")))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("medicoId")))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("inicio")));
        verifyNoInteractions(service);
    }

    @Test
    void conflitoRetorna409() throws Exception {
        when(service.agendar(any(), any())).thenThrow(new ConflitoException("O médico já possui consulta agendada nesse horário"));

        mockMvc.perform(post("/api/consultas").contentType(MediaType.APPLICATION_JSON).content(CORPO))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflito"));
    }

    @Test
    void violacaoDeExclusionConstraintRetorna409ComMensagemAmigavel() throws Exception {
        when(service.agendar(any(), any())).thenThrow(new DataIntegrityViolationException("erro",
                new SQLException("conflicting key value violates exclusion constraint \"ex_consultas_medico_sem_sobreposicao\"")));

        mockMvc.perform(post("/api/consultas").contentType(MediaType.APPLICATION_JSON).content(CORPO))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("O médico já possui consulta agendada nesse horário"));
    }

    @Test
    void regraDeNegocioRetorna422() throws Exception {
        when(service.agendar(any(), any())).thenThrow(new RegraDeNegocioException("Não é permitido agendar consultas no passado"));

        mockMvc.perform(post("/api/consultas").contentType(MediaType.APPLICATION_JSON).content(CORPO))
                .andExpect(status().is(422));
    }

    @Test
    void dataInvalidaRetorna400() throws Exception {
        mockMvc.perform(post("/api/consultas").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pacienteId\":1,\"medicoId\":2,\"inicio\":\"amanhã\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void inicioComSegundosRetorna400SemChamarServico() throws Exception {
        mockMvc.perform(post("/api/consultas").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pacienteId\":1,\"medicoId\":2,\"inicio\":\"2030-01-15T14:00:30-03:00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("inicio")));
        verifyNoInteractions(service);
    }

    @Test
    void inicioComFracaoDeSegundoRetorna400SemChamarServico() throws Exception {
        mockMvc.perform(post("/api/consultas").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pacienteId\":1,\"medicoId\":2,\"inicio\":\"2030-01-15T14:00:00.5-03:00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("inicio")));
        verifyNoInteractions(service);
    }

    @Test
    void timeoutDeConsultaRetorna503() throws Exception {
        when(service.agendar(any(), any())).thenThrow(new QueryTimeoutException("x"));

        mockMvc.perform(post("/api/consultas").contentType(MediaType.APPLICATION_JSON).content(CORPO))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.title").value("Serviço temporariamente indisponível"));
    }

    @Test
    void poolEsgotadoRetorna503() throws Exception {
        when(service.agendar(any(), any())).thenThrow(new CannotCreateTransactionException("x"));

        mockMvc.perform(post("/api/consultas").contentType(MediaType.APPLICATION_JSON).content(CORPO))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "1"))
                .andExpect(jsonPath("$.title").value("Serviço temporariamente indisponível"));
    }

    @Test
    void lockNaoObtidoRetorna409DeConcorrencia() throws Exception {
        when(service.agendar(any(), any())).thenThrow(new CannotAcquireLockException("x"));

        mockMvc.perform(post("/api/consultas").contentType(MediaType.APPLICATION_JSON).content(CORPO))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflito de concorrência"));
    }

    @Test
    void agendarRepassaOUsuarioLogadoAoServico() throws Exception {
        OffsetDateTime inicio = OffsetDateTime.parse("2030-01-15T14:00:00-03:00");
        when(service.agendar(any(), any())).thenReturn(new ConsultaResponse(5L,
                new ConsultaResponse.Resumo(1L, "P"), new ConsultaResponse.Resumo(2L, "M"),
                inicio, inicio.plusMinutes(30), StatusConsulta.AGENDADA, null, null, null));

        mockMvc.perform(post("/api/consultas").contentType(MediaType.APPLICATION_JSON).content(CORPO))
                .andExpect(status().isCreated());

        ArgumentCaptor<UsuarioLogado> captor = ArgumentCaptor.forClass(UsuarioLogado.class);
        verify(service).agendar(any(AgendarConsultaRequest.class), captor.capture());
        assertThat(captor.getValue().id()).isEqualTo(910L);
        assertThat(captor.getValue().papel()).isEqualTo(Papel.RECEPCAO);
    }

    @Test
    @ComUsuario(id = 930, papel = Papel.PACIENTE, pacienteId = 1)
    void cancelarRepassaOPacienteLogadoEDevolveResponsavel() throws Exception {
        OffsetDateTime inicio = OffsetDateTime.parse("2030-01-15T14:00:00-03:00");
        when(service.cancelar(eq(5L), any(CancelarConsultaRequest.class), any(UsuarioLogado.class)))
                .thenReturn(new ConsultaResponse(5L, new ConsultaResponse.Resumo(1L, "P"),
                        new ConsultaResponse.Resumo(2L, "M"), inicio, inicio.plusMinutes(30),
                        StatusConsulta.CANCELADA, "Imprevisto", inicio.minusDays(1),
                        new ResponsavelResponse(930L, Papel.PACIENTE)));

        mockMvc.perform(post("/api/consultas/5/cancelamento").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivo\":\"Imprevisto\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canceladaPor.usuarioId").value(930))
                .andExpect(jsonPath("$.canceladaPor.papel").value("PACIENTE"));

        ArgumentCaptor<UsuarioLogado> captor = ArgumentCaptor.forClass(UsuarioLogado.class);
        verify(service).cancelar(eq(5L), any(CancelarConsultaRequest.class), captor.capture());
        assertThat(captor.getValue().id()).isEqualTo(930L);
        assertThat(captor.getValue().papel()).isEqualTo(Papel.PACIENTE);
        assertThat(captor.getValue().pacienteId()).isEqualTo(1L);
    }

    @Test
    @ComUsuario(id = 940, papel = Papel.MEDICO, medicoId = 2)
    void buscarEListarRepassamOMedicoLogado() throws Exception {
        when(service.buscar(eq(5L), any(UsuarioLogado.class)))
                .thenThrow(new RecursoNaoEncontradoException("Consulta", 5L));
        when(service.listar(any(), any(), any(), any(), any(), any(), any(UsuarioLogado.class)))
                .thenReturn(Page.empty());

        mockMvc.perform(get("/api/consultas/5")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/consultas")).andExpect(status().isOk());

        ArgumentCaptor<UsuarioLogado> captor = ArgumentCaptor.forClass(UsuarioLogado.class);
        verify(service).buscar(eq(5L), captor.capture());
        verify(service).listar(any(), any(), any(), any(), any(), any(), captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(usuario -> {
            assertThat(usuario.id()).isEqualTo(940L);
            assertThat(usuario.papel()).isEqualTo(Papel.MEDICO);
            assertThat(usuario.medicoId()).isEqualTo(2L);
        });
    }
}
