package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.StatusAtendimento;
import com.exemplo.agendamento.dto.AtendimentoResponse;
import com.exemplo.agendamento.dto.CancelarAtendimentoRequest;
import com.exemplo.agendamento.dto.ConsultaResponse;
import com.exemplo.agendamento.dto.FilaResponse;
import com.exemplo.agendamento.dto.HistoricoStatusAtendimentoResponse;
import com.exemplo.agendamento.dto.ResponsavelResponse;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.AtendimentoService;
import com.exemplo.agendamento.support.ComUsuario;
import com.exemplo.agendamento.support.SegurancaWebMvc;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AtendimentoController.class)
@Import(SegurancaWebMvc.class)
@ComUsuario(id = 910, papel = Papel.RECEPCAO)
class AtendimentoControllerTest {

    private static final OffsetDateTime INICIO = OffsetDateTime.parse("2030-01-10T10:00:00-03:00");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AtendimentoService service;

    private static AtendimentoResponse atendimento(Long id, StatusAtendimento status) {
        return new AtendimentoResponse(id, 5L, new ConsultaResponse.Resumo(1L, "Paciente"),
                new ConsultaResponse.Resumo(2L, "Médico"), INICIO, INICIO.plusMinutes(30), status,
                INICIO.minusMinutes(20), new ResponsavelResponse(910L, Papel.RECEPCAO),
                null, null, null, null, 20L, null);
    }

    private ResultActions cancelar(String corpo) throws Exception {
        return mockMvc.perform(post("/api/atendimentos/7/cancelar")
                .contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    @Test
    void checkinRetorna201ComLocationDoAtendimento() throws Exception {
        when(service.checkin(eq(5L), any(UsuarioLogado.class)))
                .thenReturn(atendimento(7L, StatusAtendimento.AGUARDANDO));

        mockMvc.perform(post("/api/consultas/5/check-in"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/atendimentos/7"))
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.consultaId").value(5))
                .andExpect(jsonPath("$.status").value("AGUARDANDO"))
                .andExpect(jsonPath("$.checkinEm").value("2030-01-10T09:40:00-03:00"))
                .andExpect(jsonPath("$.checkinPor.papel").value("RECEPCAO"))
                .andExpect(jsonPath("$.chamadoEm").value(nullValue()));
    }

    @Test
    @ComUsuario(id = 930, papel = Papel.MEDICO, medicoId = 2)
    void medicoNaoFazCheckin() throws Exception {
        mockMvc.perform(post("/api/consultas/5/check-in"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        verifyNoInteractions(service);
    }

    @Test
    void checkinRepetidoRetorna409() throws Exception {
        when(service.checkin(any(), any())).thenThrow(new ConflitoException(AtendimentoService.CHECKIN_JA_REALIZADO));

        mockMvc.perform(post("/api/consultas/5/check-in"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Check-in já realizado para essa consulta"));
    }

    @Test
    void checkinForaDaJanelaRetorna422() throws Exception {
        when(service.checkin(any(), any())).thenThrow(new RegraDeNegocioException(
                "Check-in permitido somente a partir de 1 hora antes do início da consulta"));

        mockMvc.perform(post("/api/consultas/5/check-in"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail")
                        .value("Check-in permitido somente a partir de 1 hora antes do início da consulta"));
    }

    @Test
    void violacaoDasConstraintsDaFilaViraConflitoComMensagemAmigavel() throws Exception {
        when(service.checkin(any(), any())).thenThrow(new DataIntegrityViolationException("erro",
                new SQLException("duplicate key value violates unique constraint \"uk_atendimentos_consulta\"")));
        when(service.iniciar(any(), any())).thenThrow(new DataIntegrityViolationException("erro",
                new SQLException("duplicate key value violates unique constraint "
                        + "\"uk_atendimentos_medico_em_atendimento\"")));

        mockMvc.perform(post("/api/consultas/5/check-in"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Check-in já realizado para essa consulta"));
        mockMvc.perform(post("/api/atendimentos/7/iniciar"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("O médico já está com um paciente em atendimento"));
    }

    @Test
    void filaRepassaDataEFiltro() throws Exception {
        LocalDate dia = LocalDate.of(2030, 1, 10);
        when(service.fila(eq(2L), eq(dia), eq(true), eq(true), any(UsuarioLogado.class)))
                .thenReturn(new FilaResponse(2L, dia, 1, 0,
                        List.of(new FilaResponse.Item(null, atendimento(6L, StatusAtendimento.CHAMADO)),
                                new FilaResponse.Item(1, atendimento(7L, StatusAtendimento.AGUARDANDO)))));

        mockMvc.perform(get("/api/medicos/2/fila").param("data", "2030-01-10").param("incluirEncerrados", "true")
                        .param("incluirAgendados", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("2030-01-10"))
                .andExpect(jsonPath("$.aguardando").value(1))
                .andExpect(jsonPath("$.agendados").value(0))
                .andExpect(jsonPath("$.itens[1].atendimento.tempoEsperaMinutos").value(20))
                .andExpect(jsonPath("$.itens[1].atendimento.duracaoMinutos").value(nullValue()))
                .andExpect(jsonPath("$.itens.length()").value(2))
                .andExpect(jsonPath("$.itens[0].posicao").value(nullValue()))
                .andExpect(jsonPath("$.itens[0].atendimento.status").value("CHAMADO"))
                .andExpect(jsonPath("$.itens[1].posicao").value(1));
    }

    @Test
    void filaSemDataUsaHojeESoAtivos() throws Exception {
        when(service.fila(eq(2L), isNull(), eq(false), eq(false), any(UsuarioLogado.class)))
                .thenReturn(new FilaResponse(2L, LocalDate.of(2030, 1, 10), 0, 0, List.of()));

        mockMvc.perform(get("/api/medicos/2/fila")).andExpect(status().isOk());
        verify(service).fila(eq(2L), isNull(), eq(false), eq(false), any(UsuarioLogado.class));
    }

    @Test
    void filaComDataInvalidaRetorna400() throws Exception {
        mockMvc.perform(get("/api/medicos/2/fila").param("data", "10/01/2030"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    @ComUsuario(id = 931, papel = Papel.MEDICO, medicoId = 9)
    void filaDeOutroMedicoRetorna403() throws Exception {
        when(service.fila(any(), any(), eq(false), eq(false), any())).thenThrow(new AccessDeniedException("Fila de outro médico"));

        mockMvc.perform(get("/api/medicos/2/fila")).andExpect(status().isForbidden());
    }

    @Test
    void acoesDeStatusRetornam200() throws Exception {
        when(service.chamar(eq(7L), any())).thenReturn(atendimento(7L, StatusAtendimento.CHAMADO));
        when(service.iniciar(eq(7L), any())).thenReturn(atendimento(7L, StatusAtendimento.EM_ATENDIMENTO));
        when(service.finalizar(eq(7L), any())).thenReturn(atendimento(7L, StatusAtendimento.FINALIZADO));
        when(service.registrarNaoComparecimento(eq(7L), any()))
                .thenReturn(atendimento(7L, StatusAtendimento.NAO_COMPARECEU));

        mockMvc.perform(post("/api/atendimentos/7/chamar")).andExpect(jsonPath("$.status").value("CHAMADO"));
        mockMvc.perform(post("/api/atendimentos/7/iniciar")).andExpect(jsonPath("$.status").value("EM_ATENDIMENTO"));
        mockMvc.perform(post("/api/atendimentos/7/finalizar")).andExpect(jsonPath("$.status").value("FINALIZADO"));
        mockMvc.perform(post("/api/atendimentos/7/nao-compareceu"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NAO_COMPARECEU"));
    }

    @Test
    void transicaoInvalidaRetorna422EConflitoDeVersao409() throws Exception {
        when(service.finalizar(any(), any())).thenThrow(
                new RegraDeNegocioException("Atendimento com status AGUARDANDO não pode passar para FINALIZADO"));
        when(service.chamar(any(), any())).thenThrow(new OptimisticLockingFailureException("versão"));

        mockMvc.perform(post("/api/atendimentos/7/finalizar"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Atendimento com status AGUARDANDO não pode passar para FINALIZADO"));
        mockMvc.perform(post("/api/atendimentos/7/chamar"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflito de concorrência"));
    }

    @Test
    void cancelarExigeMotivo() throws Exception {
        cancelar("{}")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("motivo")));
        cancelar("{\"motivo\":\"   \"}").andExpect(status().isBadRequest());
        cancelar("{\"motivo\":\"%s\"}".formatted("x".repeat(256))).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void cancelarRetorna200() throws Exception {
        AtendimentoResponse cancelado = atendimento(7L, StatusAtendimento.CANCELADO);
        when(service.cancelar(eq(7L), eq(new CancelarAtendimentoRequest("Paciente desistiu")), any()))
                .thenReturn(cancelado);

        cancelar("{\"motivo\":\"Paciente desistiu\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELADO"));
    }

    @Test
    void atendimentoInexistenteRetorna404() throws Exception {
        when(service.buscar(eq(7L), any())).thenThrow(new RecursoNaoEncontradoException("Atendimento", 7L));

        mockMvc.perform(get("/api/atendimentos/7")).andExpect(status().isNotFound());
    }

    @Test
    void historicoRetornaMudancasDeStatus() throws Exception {
        when(service.historico(eq(7L), any())).thenReturn(List.of(
                new HistoricoStatusAtendimentoResponse(1L, StatusAtendimento.AGENDADO, StatusAtendimento.AGUARDANDO, null,
                        INICIO.minusMinutes(20), new ResponsavelResponse(910L, Papel.RECEPCAO)),
                new HistoricoStatusAtendimentoResponse(2L, StatusAtendimento.AGUARDANDO, StatusAtendimento.CHAMADO,
                        null, INICIO, new ResponsavelResponse(930L, Papel.MEDICO))));

        mockMvc.perform(get("/api/atendimentos/7/historico"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].statusAnterior").value("AGENDADO"))
                .andExpect(jsonPath("$[0].statusNovo").value("AGUARDANDO"))
                .andExpect(jsonPath("$[1].alteradoPor.papel").value("MEDICO"));
    }

    @Test
    void chamarProximoRepassaMedicoEData() throws Exception {
        when(service.chamarProximo(eq(2L), eq(LocalDate.of(2030, 1, 10)), any(UsuarioLogado.class)))
                .thenReturn(atendimento(7L, StatusAtendimento.CHAMADO));

        mockMvc.perform(post("/api/medicos/2/fila/chamar-proximo").param("data", "2030-01-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.status").value("CHAMADO"));
    }

    @Test
    void chamarProximoComFilaVaziaRetorna422() throws Exception {
        when(service.chamarProximo(eq(2L), isNull(), any(UsuarioLogado.class)))
                .thenThrow(new RegraDeNegocioException(AtendimentoService.FILA_VAZIA));

        mockMvc.perform(post("/api/medicos/2/fila/chamar-proximo"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(AtendimentoService.FILA_VAZIA));
    }
}
