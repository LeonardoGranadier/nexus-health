package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.service.AceiteService;
import com.exemplo.agendamento.service.AtendimentoService;
import com.exemplo.agendamento.service.AutenticacaoService;
import com.exemplo.agendamento.service.BloqueioAgendaService;
import com.exemplo.agendamento.service.DisponibilidadeService;
import com.exemplo.agendamento.service.FeriadoService;
import com.exemplo.agendamento.service.ConsultaService;
import com.exemplo.agendamento.service.DocumentoLegalService;
import com.exemplo.agendamento.service.MedicoService;
import com.exemplo.agendamento.service.PacienteService;
import com.exemplo.agendamento.service.ReagendamentoService;
import com.exemplo.agendamento.service.UsuarioService;
import com.exemplo.agendamento.security.UsuarioAutenticado;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.support.ComUsuario;
import com.exemplo.agendamento.support.SegurancaWebMvc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regras por URL do {@code SecurityConfig} no nível HTTP: 401 sem token ou com token inválido e 403 para papéis sem
 * permissão, sempre sem chegar ao serviço.
 */
@WebMvcTest
@Import(SegurancaWebMvc.class)
@ComUsuario(id = 910, papel = Papel.RECEPCAO)
class AutorizacaoPorPapelControllerTest {

    private static final String CORPO_CONSULTA = """
            {"pacienteId":1,"medicoId":2,"inicio":"2030-01-15T14:00:00-03:00"}""";
    private static final String CORPO_DOCUMENTO = """
            {"tipo":"TERMOS_DE_USO","versao":"2.0","titulo":"Termos fictícios","conteudo":"Texto fictício"}""";
    private static final String CORPO_MEDICO = """
            {"nome":"Dr. João Exemplo","crm":"123456/SP","especialidade":"CARDIOLOGIA","email":"joao.exemplo@exemplo.com"}""";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private ConsultaService consultaService;
    @MockitoBean
    private ReagendamentoService reagendamentoService;
    @MockitoBean
    private DocumentoLegalService documentoService;
    @MockitoBean
    private AceiteService aceiteService;
    @MockitoBean
    private MedicoService medicoService;
    @MockitoBean
    private PacienteService pacienteService;
    @MockitoBean
    private UsuarioService usuarioService;
    @MockitoBean
    private AutenticacaoService autenticacaoService;
    @MockitoBean
    private DisponibilidadeService disponibilidadeService;
    @MockitoBean
    private BloqueioAgendaService bloqueioAgendaService;
    @MockitoBean
    private FeriadoService feriadoService;
    @MockitoBean
    private AtendimentoService atendimentoService;
    @MockitoBean
    private com.exemplo.agendamento.service.ProntuarioService prontuarioService;
    @MockitoBean
    private com.exemplo.agendamento.service.NotificacaoService notificacaoService;
    @MockitoBean
    private com.exemplo.agendamento.service.FinanceiroService financeiroService;
    @MockitoBean
    private com.exemplo.agendamento.service.DashboardService dashboardService;

    /** Autenticação com o papel informado, sobrescrevendo o {@link ComUsuario} da classe (testes parametrizados). */
    private static RequestPostProcessor comPapel(Papel papel) {
        UsuarioLogado usuario = new UsuarioLogado(920L, papel,
                papel == Papel.PACIENTE ? 1L : null, papel == Papel.MEDICO ? 2L : null, UUID.randomUUID());
        return authentication(new UsuarioAutenticado(usuario, "token-ficticio"));
    }

    private ResultActions executar(MockHttpServletRequestBuilder requisicao, Papel papel) throws Exception {
        return mockMvc.perform(requisicao.with(comPapel(papel)));
    }

    private static MockHttpServletRequestBuilder postJson(String url, String corpo) {
        return post(url).contentType(MediaType.APPLICATION_JSON).content(corpo);
    }

    private static void esperarAcessoNegado(ResultActions resultado) throws Exception {
        resultado.andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Acesso negado"));
    }

    // ---------- 401 ----------

    @Test
    @WithAnonymousUser
    void semAutenticacaoRetorna401ProblemDetailComBearerSemChamarServico() throws Exception {
        mockMvc.perform(get("/api/consultas/5"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Não autenticado"))
                .andExpect(jsonPath("$.detail").value("Token de acesso ausente, inválido ou expirado"));
        mockMvc.perform(postJson("/api/consultas", CORPO_CONSULTA))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(consultaService, autenticacaoService);
    }

    @Test
    @WithAnonymousUser
    void tokenInvalidoNoCabecalhoRetorna401SemChamarServico() throws Exception {
        when(jwtDecoder.decode(anyString())).thenThrow(new BadJwtException("assinatura inválida"));

        mockMvc.perform(get("/api/consultas/5").header(HttpHeaders.AUTHORIZATION, "Bearer token-ficticio-invalido"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Não autenticado"))
                .andExpect(jsonPath("$.detail").value("Token de acesso ausente, inválido ou expirado"));
        verifyNoInteractions(consultaService);
    }

    // ---------- endpoints públicos ----------

    @Test
    @WithAnonymousUser
    void documentosVigentesSaoPublicos() throws Exception {
        when(documentoService.vigentes()).thenReturn(List.of());

        mockMvc.perform(get("/api/documentos-legais/vigentes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ---------- administração: só ADMIN ----------

    @ParameterizedTest
    @EnumSource(value = Papel.class, names = {"RECEPCAO", "MEDICO", "PACIENTE"})
    void usuariosSaoExclusivosDoAdmin(Papel papel) throws Exception {
        esperarAcessoNegado(executar(get("/api/usuarios"), papel));
        esperarAcessoNegado(executar(get("/api/usuarios/7"), papel));
        esperarAcessoNegado(executar(postJson("/api/usuarios", """
                {"email":"novo.usuario@exemplo.com","senha":"Senha-ficticia-123","papel":"RECEPCAO"}"""), papel));
        esperarAcessoNegado(executar(post("/api/usuarios/7/desativacao"), papel));
        verifyNoInteractions(usuarioService);
    }

    @Test
    void adminListaUsuarios() throws Exception {
        when(usuarioService.listar(any())).thenReturn(Page.empty());

        executar(get("/api/usuarios"), Papel.ADMIN)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElementos").value(0));
    }

    @ParameterizedTest
    @EnumSource(value = Papel.class, names = {"RECEPCAO", "MEDICO", "PACIENTE"})
    void cadastroEAtivacaoDeDocumentoLegalSaoExclusivosDoAdmin(Papel papel) throws Exception {
        esperarAcessoNegado(executar(postJson("/api/documentos-legais", CORPO_DOCUMENTO), papel));
        esperarAcessoNegado(executar(post("/api/documentos-legais/3/ativacao"), papel));
        esperarAcessoNegado(executar(get("/api/documentos-legais"), papel));
        verifyNoInteractions(documentoService);
    }

    @ParameterizedTest
    @EnumSource(value = Papel.class, names = {"RECEPCAO", "MEDICO", "PACIENTE"})
    void cadastroDeMedicoEExclusivoDoAdmin(Papel papel) throws Exception {
        esperarAcessoNegado(executar(postJson("/api/medicos", CORPO_MEDICO), papel));
        verifyNoInteractions(medicoService);
    }

    // ---------- pacientes ----------

    @ParameterizedTest
    @EnumSource(value = Papel.class, names = {"MEDICO", "PACIENTE"})
    void listagemECadastroDePacientesSaoDaEquipe(Papel papel) throws Exception {
        esperarAcessoNegado(executar(get("/api/pacientes"), papel));
        esperarAcessoNegado(executar(postJson("/api/pacientes", """
                {"nome":"Maria Fictícia","cpf":"52998224725","email":"maria.ficticia@exemplo.com",
                 "dataNascimento":"1990-05-20"}"""), papel));
        verifyNoInteractions(pacienteService);
    }

    @ParameterizedTest
    @EnumSource(value = Papel.class, names = {"ADMIN", "RECEPCAO"})
    void equipeListaPacientes(Papel papel) throws Exception {
        when(pacienteService.listar(any(), any())).thenReturn(Page.empty());

        executar(get("/api/pacientes"), papel).andExpect(status().isOk());
    }

    @Test
    void medicoNaoAcessaCadastroNemAceitesDePaciente() throws Exception {
        esperarAcessoNegado(executar(get("/api/pacientes/1"), Papel.MEDICO));
        esperarAcessoNegado(executar(get("/api/pacientes/1/aceites"), Papel.MEDICO));
        verifyNoInteractions(pacienteService, aceiteService);
    }

    // ---------- consultas: o médico só lê ----------

    @Test
    void medicoNaoAgendaCancelaNemReagenda() throws Exception {
        esperarAcessoNegado(executar(postJson("/api/consultas", CORPO_CONSULTA), Papel.MEDICO));
        esperarAcessoNegado(executar(postJson("/api/consultas/5/cancelamento", """
                {"motivo":"Agenda cheia"}"""), Papel.MEDICO));
        esperarAcessoNegado(executar(postJson("/api/consultas/5/reagendamento", """
                {"novoInicio":"2030-01-16T10:00:00-03:00"}"""), Papel.MEDICO));
        verifyNoInteractions(consultaService, reagendamentoService);
    }

    @Test
    void medicoLeConsultas() throws Exception {
        when(consultaService.listar(any(), any(), any(), any(), any(), any(), any())).thenReturn(Page.empty());

        executar(get("/api/consultas"), Papel.MEDICO).andExpect(status().isOk());
    }

    // ---------- check-in e fila de atendimento ----------

    @ParameterizedTest
    @EnumSource(value = Papel.class, names = {"MEDICO", "PACIENTE"})
    void checkinEExclusivoDaEquipe(Papel papel) throws Exception {
        esperarAcessoNegado(executar(post("/api/consultas/5/check-in"), papel));
        verifyNoInteractions(atendimentoService);
    }

    @Test
    void pacienteNaoVeFilaNemMexeEmAtendimento() throws Exception {
        esperarAcessoNegado(executar(get("/api/medicos/2/fila"), Papel.PACIENTE));
        esperarAcessoNegado(executar(post("/api/medicos/2/fila/chamar-proximo"), Papel.PACIENTE));
        esperarAcessoNegado(executar(get("/api/atendimentos/7"), Papel.PACIENTE));
        esperarAcessoNegado(executar(get("/api/atendimentos/7/historico"), Papel.PACIENTE));
        for (String acao : List.of("chamar", "iniciar", "finalizar", "nao-compareceu")) {
            esperarAcessoNegado(executar(post("/api/atendimentos/7/" + acao), Papel.PACIENTE));
        }
        esperarAcessoNegado(executar(postJson("/api/atendimentos/7/cancelar", """
                {"motivo":"Desistência"}"""), Papel.PACIENTE));
        verifyNoInteractions(atendimentoService);
    }

    @ParameterizedTest
    @EnumSource(value = Papel.class, names = {"ADMIN", "RECEPCAO", "MEDICO"})
    void equipeEMedicoChegamAoServicoDaFila(Papel papel) throws Exception {
        executar(get("/api/medicos/2/fila"), papel).andExpect(status().isOk());
        executar(post("/api/atendimentos/7/chamar"), papel).andExpect(status().isOk());
        executar(post("/api/medicos/2/fila/chamar-proximo"), papel).andExpect(status().isOk());
    }

    @Test
    void rotaNaoMapeadaNasRegrasENegada() throws Exception {
        executar(get("/api/inexistente"), Papel.ADMIN).andExpect(status().isForbidden());
    }
}
