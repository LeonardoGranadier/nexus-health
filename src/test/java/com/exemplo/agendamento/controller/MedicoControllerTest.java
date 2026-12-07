package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.domain.Especialidade;
import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.dto.MedicoResponse;
import com.exemplo.agendamento.service.MedicoService;
import com.exemplo.agendamento.support.ComUsuario;
import com.exemplo.agendamento.support.SegurancaWebMvc;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Detalhe do médico: e-mail completo só para a equipe e para o próprio médico. */
@WebMvcTest(MedicoController.class)
@Import(SegurancaWebMvc.class)
@ComUsuario(id = 930, papel = Papel.PACIENTE, pacienteId = 1)
class MedicoControllerTest {

    private static final String EMAIL = "joao.exemplo@exemplo.com";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MedicoService service;

    @BeforeEach
    void configurar() {
        when(service.buscar(2L)).thenReturn(new MedicoResponse(2L, "Dr. João Exemplo", "123456/SP",
                Especialidade.CARDIOLOGIA, EMAIL));
    }

    @Test
    void pacienteRecebeEmailMascarado() throws Exception {
        mockMvc.perform(get("/api/medicos/2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("j***@exemplo.com"))
                .andExpect(jsonPath("$.crm").value("123456/SP"));
    }

    @Test
    @ComUsuario(id = 940, papel = Papel.MEDICO, medicoId = 3)
    void outroMedicoRecebeEmailMascarado() throws Exception {
        mockMvc.perform(get("/api/medicos/2")).andExpect(jsonPath("$.email").value("j***@exemplo.com"));
    }

    @Test
    @ComUsuario(id = 940, papel = Papel.MEDICO, medicoId = 2)
    void proprioMedicoRecebeEmailCompleto() throws Exception {
        mockMvc.perform(get("/api/medicos/2")).andExpect(status().isOk()).andExpect(jsonPath("$.email").value(EMAIL));
    }

    @Test
    @ComUsuario(id = 910, papel = Papel.RECEPCAO)
    void recepcaoRecebeEmailCompleto() throws Exception {
        mockMvc.perform(get("/api/medicos/2")).andExpect(status().isOk()).andExpect(jsonPath("$.email").value(EMAIL));
    }
}
