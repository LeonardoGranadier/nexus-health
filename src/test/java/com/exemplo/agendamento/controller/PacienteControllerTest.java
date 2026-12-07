package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.TipoDocumentoLegal;
import com.exemplo.agendamento.dto.AceiteResponse;
import com.exemplo.agendamento.dto.PacienteResponse;
import com.exemplo.agendamento.service.AceiteService;
import com.exemplo.agendamento.service.PacienteService;
import com.exemplo.agendamento.support.ComUsuario;
import com.exemplo.agendamento.support.SegurancaWebMvc;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Paciente só enxerga o próprio cadastro e os próprios aceites; o de outro paciente responde 404. */
@WebMvcTest({PacienteController.class, AceiteController.class})
@Import(SegurancaWebMvc.class)
@ComUsuario(id = 930, papel = Papel.PACIENTE, pacienteId = 1)
class PacienteControllerTest {

    private static final OffsetDateTime DATA = OffsetDateTime.parse("2030-01-10T09:00:00-03:00");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PacienteService pacienteService;
    @MockitoBean
    private AceiteService aceiteService;

    private static PacienteResponse paciente(Long id) {
        return new PacienteResponse(id, "Maria Fictícia", "52998224725", "maria.ficticia@exemplo.com",
                "11987654321", LocalDate.of(1990, 5, 20));
    }

    @Test
    void pacienteAcessaOProprioCadastro() throws Exception {
        when(pacienteService.buscar(eq(1L), any())).thenReturn(paciente(1L));

        mockMvc.perform(get("/api/pacientes/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.cpf").value("52998224725"));
    }

    @Test
    void cadastroDeOutroPacienteRetorna404SemChamarServico() throws Exception {
        mockMvc.perform(get("/api/pacientes/2"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Recurso não encontrado"));
        verifyNoInteractions(pacienteService);
    }

    @Test
    @ComUsuario(id = 910, papel = Papel.RECEPCAO)
    void recepcaoAcessaQualquerPaciente() throws Exception {
        when(pacienteService.buscar(eq(2L), any())).thenReturn(paciente(2L).mascarado());

        mockMvc.perform(get("/api/pacientes/2")).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(2));
    }

    @Test
    void pacienteVeOsPropriosAceites() throws Exception {
        when(aceiteService.historico(eq(1L), any())).thenReturn(List.of(new AceiteResponse(8L, 1L, 3L,
                TipoDocumentoLegal.TERMOS_DE_USO, "2.0", "hash-ficticio", DATA)));

        mockMvc.perform(get("/api/pacientes/1/aceites"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(8));
    }

    @Test
    void aceitesDeOutroPacienteRetornam404SemChamarServico() throws Exception {
        mockMvc.perform(get("/api/pacientes/2/aceites")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/pacientes/2/aceites/pendencias")).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/pacientes/2/aceites").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documentoId\":3}"))
                .andExpect(status().isNotFound());
        verifyNoInteractions(aceiteService);
    }

    @Test
    void pacienteRegistraOProprioAceite() throws Exception {
        AceiteResponse aceite = new AceiteResponse(8L, 1L, 3L, TipoDocumentoLegal.TERMOS_DE_USO, "2.0",
                "hash-ficticio", DATA);
        when(aceiteService.aceitar(eq(1L), any(), any())).thenReturn(new AceiteService.Registro(aceite, true));

        mockMvc.perform(post("/api/pacientes/1/aceites").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"documentoId\":3}"))
                .andExpect(status().isCreated());
    }
}
