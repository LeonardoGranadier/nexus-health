package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.dto.LoginRequest;
import com.exemplo.agendamento.dto.TokensResponse;
import com.exemplo.agendamento.dto.UsuarioResponse;
import com.exemplo.agendamento.exception.LoginBloqueadoException;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.AutenticacaoService;
import com.exemplo.agendamento.support.ComUsuario;
import com.exemplo.agendamento.support.SegurancaWebMvc;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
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

@WebMvcTest(AutenticacaoController.class)
@Import(SegurancaWebMvc.class)
@ComUsuario(id = 910, papel = Papel.RECEPCAO)
class AutenticacaoControllerTest {

    private static final String CORPO_LOGIN = """
            {"email":"recepcao@exemplo.com","senha":"Senha-ficticia-123"}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AutenticacaoService service;

    private static TokensResponse tokens() {
        return TokensResponse.de("access-ficticio", Duration.ofMinutes(15), "refresh-ficticio", Duration.ofDays(7));
    }

    @Test
    @WithAnonymousUser
    void loginEPublicoERetornaTokens() throws Exception {
        when(service.login(any(LoginRequest.class), any())).thenReturn(tokens());

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(CORPO_LOGIN)
                        .with(requisicao -> {
                            requisicao.setRemoteAddr("203.0.113.7");
                            return requisicao;
                        }))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tipo").value("Bearer"))
                .andExpect(jsonPath("$.accessToken").value("access-ficticio"))
                .andExpect(jsonPath("$.expiraEmSegundos").value(900))
                .andExpect(jsonPath("$.refreshToken").value("refresh-ficticio"))
                .andExpect(jsonPath("$.refreshExpiraEmSegundos").value(604800));
        ArgumentCaptor<LoginRequest> captor = ArgumentCaptor.forClass(LoginRequest.class);
        verify(service).login(captor.capture(), eq("203.0.113.7"));
        assertThat(captor.getValue().email()).isEqualTo("recepcao@exemplo.com");
    }

    @Test
    @WithAnonymousUser
    void loginBloqueadoRetorna429ComRetryAfter() throws Exception {
        when(service.login(any(), any())).thenThrow(new LoginBloqueadoException(Duration.ofSeconds(90).plusMillis(1)));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(CORPO_LOGIN))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "91"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Muitas tentativas"))
                .andExpect(jsonPath("$.detail").value("Muitas tentativas de login. Tente novamente mais tarde."));
    }

    @Test
    @WithAnonymousUser
    void credenciaisInvalidasRetornam401() throws Exception {
        when(service.login(any(), any())).thenThrow(new BadCredentialsException("E-mail ou senha inválidos"));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(CORPO_LOGIN))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Não autenticado"))
                .andExpect(jsonPath("$.detail").value("E-mail ou senha inválidos"));
    }

    @Test
    @WithAnonymousUser
    void loginComCorpoInvalidoRetorna400SemChamarServico() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("email")))
                .andExpect(jsonPath("$.erros[*].campo", hasItem("senha")));
        verifyNoInteractions(service);
    }

    @Test
    @WithAnonymousUser
    void renovacaoEPublica() throws Exception {
        when(service.renovar(anyString())).thenReturn(tokens());

        mockMvc.perform(post("/api/auth/renovacao").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"refresh-ficticio\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access-ficticio"));
        verify(service).renovar("refresh-ficticio");
    }

    @Test
    @WithAnonymousUser
    void renovacaoRecusadaRetorna401() throws Exception {
        when(service.renovar(anyString()))
                .thenThrow(new BadCredentialsException("Refresh token inválido, expirado ou já utilizado"));

        mockMvc.perform(post("/api/auth/renovacao").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"refresh-ficticio\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Refresh token inválido, expirado ou já utilizado"));
    }

    @Test
    void logoutAutenticadoRetorna204EEncerraASessaoDoUsuario() throws Exception {
        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isNoContent());

        ArgumentCaptor<UsuarioLogado> captor = ArgumentCaptor.forClass(UsuarioLogado.class);
        verify(service).logout(captor.capture());
        assertThat(captor.getValue().id()).isEqualTo(910L);
        assertThat(captor.getValue().papel()).isEqualTo(Papel.RECEPCAO);
        assertThat(captor.getValue().sessaoId()).isNotNull();
    }

    @Test
    @WithAnonymousUser
    void logoutSemAutenticacaoRetorna401() throws Exception {
        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
        verifyNoInteractions(service);
    }

    @Test
    @ComUsuario(id = 930, papel = Papel.PACIENTE, pacienteId = 1)
    void euRetornaOUsuarioLogado() throws Exception {
        when(service.eu(any(UsuarioLogado.class))).thenReturn(new UsuarioResponse(930L, "maria.ficticia@exemplo.com",
                Papel.PACIENTE, 1L, null, true, OffsetDateTime.parse("2030-01-10T09:00:00-03:00")));

        mockMvc.perform(get("/api/auth/eu"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(930))
                .andExpect(jsonPath("$.papel").value("PACIENTE"))
                .andExpect(jsonPath("$.pacienteId").value(1));
        ArgumentCaptor<UsuarioLogado> captor = ArgumentCaptor.forClass(UsuarioLogado.class);
        verify(service).eu(captor.capture());
        assertThat(captor.getValue().id()).isEqualTo(930L);
        assertThat(captor.getValue().pacienteId()).isEqualTo(1L);
    }

    @Test
    @WithAnonymousUser
    void euSemAutenticacaoRetorna401() throws Exception {
        mockMvc.perform(get("/api/auth/eu")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }
}
