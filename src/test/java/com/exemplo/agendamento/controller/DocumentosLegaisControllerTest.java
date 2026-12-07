package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.domain.DocumentoLegal;
import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.SituacaoDocumentoLegal;
import com.exemplo.agendamento.domain.TipoDocumentoLegal;
import com.exemplo.agendamento.dto.AceiteResponse;
import com.exemplo.agendamento.dto.DocumentoLegalResponse;
import com.exemplo.agendamento.exception.AceitePendenteException;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.service.AceiteService;
import com.exemplo.agendamento.service.ConsultaService;
import com.exemplo.agendamento.service.DocumentoLegalService;
import com.exemplo.agendamento.support.ComUsuario;
import com.exemplo.agendamento.support.SegurancaWebMvc;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({DocumentoLegalController.class, AceiteController.class, ConsultaController.class})
@Import(SegurancaWebMvc.class)
@ComUsuario(papel = Papel.ADMIN)
class DocumentosLegaisControllerTest {

    private static final OffsetDateTime DATA = OffsetDateTime.parse("2030-01-10T09:00:00-03:00");
    private static final String HASH = DocumentoLegal.sha256("Texto fictício");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DocumentoLegalService documentoService;
    @MockitoBean
    private AceiteService aceiteService;
    @MockitoBean
    private ConsultaService consultaService;

    private static DocumentoLegalResponse documento(SituacaoDocumentoLegal situacao, OffsetDateTime vigenteDesde) {
        return new DocumentoLegalResponse(3L, TipoDocumentoLegal.TERMOS_DE_USO, "2.0", "Termos fictícios",
                "Texto fictício", HASH, DATA, vigenteDesde, situacao);
    }

    @Test
    void cadastrarRetorna201ComLocationEHash() throws Exception {
        when(documentoService.cadastrar(any())).thenReturn(documento(SituacaoDocumentoLegal.RASCUNHO, null));

        mockMvc.perform(post("/api/documentos-legais").contentType(MediaType.APPLICATION_JSON).content("""
                        {"tipo":"TERMOS_DE_USO","versao":"2.0","titulo":"Termos fictícios","conteudo":"Texto fictício"}"""))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/documentos-legais/3"))
                .andExpect(jsonPath("$.hashSha256").value(HASH))
                .andExpect(jsonPath("$.situacao").value("RASCUNHO"));
    }

    @Test
    void cadastroInvalidoRetorna400SemChamarServico() throws Exception {
        mockMvc.perform(post("/api/documentos-legais").contentType(MediaType.APPLICATION_JSON).content("""
                        {"tipo":"CONTRATO","versao":"2 0","titulo":"","conteudo":""}"""))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/documentos-legais").contentType(MediaType.APPLICATION_JSON).content("""
                        {"versao":"2 0","titulo":"","conteudo":""}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("tipo")))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("versao")))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("titulo")))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("conteudo")));
        verifyNoInteractions(documentoService);
    }

    @Test
    void ativarSemCorpoUsaVigenciaImediata() throws Exception {
        when(documentoService.ativar(eq(3L), isNull())).thenReturn(documento(SituacaoDocumentoLegal.VIGENTE, DATA));

        mockMvc.perform(post("/api/documentos-legais/3/ativacao"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.situacao").value("VIGENTE"));
        verify(documentoService).ativar(eq(3L), isNull());
    }

    @Test
    void ativarDuasVezesRetorna409() throws Exception {
        when(documentoService.ativar(eq(3L), any())).thenThrow(new ConflitoException("A versão 2.0 já foi ativada"));

        mockMvc.perform(post("/api/documentos-legais/3/ativacao").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"vigenteDesde\":\"2030-02-01T00:00:00-03:00\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A versão 2.0 já foi ativada"));
    }

    @Test
    void versaoDuplicadaPorCorridaRetorna409ComMensagemAmigavel() throws Exception {
        when(documentoService.cadastrar(any())).thenThrow(new DataIntegrityViolationException("erro",
                new SQLException("duplicate key value violates unique constraint \"uk_documentos_legais_tipo_versao\"")));

        mockMvc.perform(post("/api/documentos-legais").contentType(MediaType.APPLICATION_JSON).content("""
                        {"tipo":"TERMOS_DE_USO","versao":"2.0","titulo":"Termos fictícios","conteudo":"Texto fictício"}"""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("versão")));
    }

    @Test
    void novoAceiteRetorna201EAceiteRepetidoRetorna200() throws Exception {
        AceiteResponse aceite = new AceiteResponse(8L, 1L, 3L, TipoDocumentoLegal.TERMOS_DE_USO, "2.0", HASH, DATA);
        when(aceiteService.aceitar(eq(1L), any(), any())).thenReturn(new AceiteService.Registro(aceite, true))
                .thenReturn(new AceiteService.Registro(aceite, false));

        mockMvc.perform(post("/api/pacientes/1/aceites").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documentoId\":3}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.versao").value("2.0"))
                .andExpect(jsonPath("$.hashSha256").value(HASH))
                .andExpect(jsonPath("$.aceitoEm").value("2030-01-10T09:00:00-03:00"));
        mockMvc.perform(post("/api/pacientes/1/aceites").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documentoId\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(8));
    }

    @Test
    void aceiteSemDocumentoRetorna400() throws Exception {
        mockMvc.perform(post("/api/pacientes/1/aceites").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("documentoId")));
        verifyNoInteractions(aceiteService);
    }

    @Test
    void agendamentoSemAceiteRetorna422ComDocumentosPendentes() throws Exception {
        DocumentoLegal termos = new DocumentoLegal(TipoDocumentoLegal.TERMOS_DE_USO, "2.0", "Termos fictícios",
                "Texto fictício", Instant.parse("2030-01-01T00:00:00Z"));
        ReflectionTestUtils.setField(termos, "id", 3L);
        when(consultaService.agendar(any(), any())).thenThrow(new AceitePendenteException(List.of(termos)));

        mockMvc.perform(post("/api/consultas").contentType(MediaType.APPLICATION_JSON).content("""
                        {"pacienteId":1,"medicoId":2,"inicio":"2030-01-15T14:00:00-03:00"}"""))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Aceite de documentos legais pendente"))
                .andExpect(jsonPath("$.detail").value(containsString("Termos de uso (versão 2.0)")))
                .andExpect(jsonPath("$.documentosPendentes[0]").value(3));
    }
}
