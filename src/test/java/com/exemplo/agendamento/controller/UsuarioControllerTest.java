package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.dto.UsuarioRequest;
import com.exemplo.agendamento.dto.UsuarioResponse;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.UsuarioService;
import com.exemplo.agendamento.support.ComUsuario;
import com.exemplo.agendamento.support.SegurancaWebMvc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UsuarioController.class)
@Import(SegurancaWebMvc.class)
@ComUsuario(id = 900, papel = Papel.ADMIN)
class UsuarioControllerTest {

    private static final OffsetDateTime CRIADO_EM = OffsetDateTime.parse("2030-01-10T09:00:00-03:00");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UsuarioService service;

    private static UsuarioResponse usuario(boolean ativo) {
        return new UsuarioResponse(7L, "nova.recepcao@exemplo.com", Papel.RECEPCAO, null, null, ativo, CRIADO_EM);
    }

    @Test
    void criarRetorna201ComLocationSemExporSenha() throws Exception {
        when(service.criar(any(UsuarioRequest.class))).thenReturn(usuario(true));

        mockMvc.perform(post("/api/usuarios").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email":"nova.recepcao@exemplo.com","senha":"Senha-ficticia-123","papel":"RECEPCAO"}"""))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/usuarios/7"))
                .andExpect(jsonPath("$.papel").value("RECEPCAO"))
                .andExpect(jsonPath("$.senha").doesNotExist());
    }

    @Test
    void senhaFracaRetorna400SemChamarServico() throws Exception {
        mockMvc.perform(post("/api/usuarios").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email":"invalido","senha":"curta","papel":null}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("email")))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("senha")))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("papel")));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Password2030!", "somenteminusculas1", "Aa1Aa1Aa1Aa1Aa1", "Nova.Recepcao-2030",
            "Troque-Esta-Senha-1"})
    void senhaForaDaPoliticaRetorna400NoCampoSenha(String senha) throws Exception {
        mockMvc.perform(post("/api/usuarios").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email":"nova.recepcao@exemplo.com","senha":"%s","papel":"RECEPCAO"}""".formatted(senha)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("senha")))
                .andExpect(jsonPath("$.erros[*].mensagem", not(hasItem(containsString(senha)))));
        verifyNoInteractions(service);
    }

    @Test
    void senhaComMaisDe72BytesRetorna400() throws Exception {
        String senha = "Aa1" + "é".repeat(37);
        mockMvc.perform(post("/api/usuarios").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email":"nova.recepcao@exemplo.com","senha":"%s","papel":"RECEPCAO"}""".formatted(senha)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erros[*].campo", hasItem("senha")));
        verifyNoInteractions(service);
    }

    @Test
    void desativarRepassaOUsuarioLogado() throws Exception {
        when(service.desativar(eq(7L), any(UsuarioLogado.class))).thenReturn(usuario(false));

        mockMvc.perform(post("/api/usuarios/7/desativacao"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ativo").value(false));
        ArgumentCaptor<UsuarioLogado> captor = ArgumentCaptor.forClass(UsuarioLogado.class);
        verify(service).desativar(eq(7L), captor.capture());
        assertThat(captor.getValue().id()).isEqualTo(900L);
        assertThat(captor.getValue().papel()).isEqualTo(Papel.ADMIN);
    }

    @Test
    void reativarRetorna200() throws Exception {
        when(service.reativar(7L)).thenReturn(usuario(true));

        mockMvc.perform(post("/api/usuarios/7/reativacao"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ativo").value(true));
    }

    @Test
    @ComUsuario(id = 910, papel = Papel.RECEPCAO)
    void recepcaoNaoCriaUsuario() throws Exception {
        mockMvc.perform(post("/api/usuarios").contentType(MediaType.APPLICATION_JSON).content("""
                        {"email":"nova.recepcao@exemplo.com","senha":"Senha-ficticia-123","papel":"ADMIN"}"""))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.title").value("Acesso negado"));
        verifyNoInteractions(service);
    }
}
