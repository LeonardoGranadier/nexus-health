package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.domain.DocumentoLegal;
import com.exemplo.agendamento.support.DadosFicticios;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DocumentosLegaisIntegrationTest extends IntegracaoBase {

    private static final String TERMOS = "TERMOS_DE_USO";
    private static final String POLITICA = "POLITICA_DE_PRIVACIDADE";

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void novaVersaoEmVigorExigeNovoAceiteEPreservaConsultasJaAgendadas() throws Exception {
        long medico = criarMedico();
        long paciente = criarPaciente();
        long consultaAntiga = idDe(agendar(paciente, medico, daquiADias(30, 9, 0)).andExpect(status().isCreated()));

        // rascunho não muda nada
        long v1 = cadastrarDocumento(TERMOS);
        agendar(paciente, medico, daquiADias(30, 10, 0)).andExpect(status().isCreated());
        aceitar(paciente, v1).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(containsString("ainda não foi publicada")));

        ativar(v1).andExpect(status().isOk()).andExpect(jsonPath("$.situacao").value("VIGENTE"));

        agendar(paciente, medico, daquiADias(30, 11, 0))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Aceite de documentos legais pendente"))
                .andExpect(jsonPath("$.documentosPendentes", hasItem((int) v1)));
        mockMvc.perform(get("/api/pacientes/{id}/aceites/pendencias", paciente))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem((int) v1)));
        // a consulta agendada antes da nova versão continua de pé
        mockMvc.perform(get("/api/consultas/{id}", consultaAntiga))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AGENDADA"));

        String primeiro = aceitar(paciente, v1).andExpect(status().isCreated())
                .andExpect(jsonPath("$.documentoId").value(v1))
                .andReturn().getResponse().getContentAsString();
        // aceite repetido é idempotente: mesmo registro, mesma data
        String repetido = aceitar(paciente, v1).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat((Object) JsonPath.read(repetido, "$.id")).isEqualTo(JsonPath.read(primeiro, "$.id"));
        assertThat((Object) JsonPath.read(repetido, "$.aceitoEm")).isEqualTo(JsonPath.read(primeiro, "$.aceitoEm"));
        agendar(paciente, medico, daquiADias(30, 11, 0)).andExpect(status().isCreated());

        // versão 2: o aceite da 1 não serve mais para novos agendamentos
        long v2 = cadastrarDocumento(TERMOS);
        ativar(v2).andExpect(status().isOk());
        agendar(paciente, medico, daquiADias(30, 12, 0)).andExpect(status().isUnprocessableContent());
        mockMvc.perform(get("/api/documentos-legais/{id}", v1)).andExpect(jsonPath("$.situacao").value("SUBSTITUIDA"));
        long outroPaciente = criarPacienteSemAceites();
        aceitar(outroPaciente, v1).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(containsString("foi substituída")));

        aceitar(paciente, v2).andExpect(status().isCreated());
        agendar(paciente, medico, daquiADias(30, 12, 0)).andExpect(status().isCreated());

        // histórico preserva os dois aceites, em ordem
        mockMvc.perform(get("/api/pacientes/{id}/aceites", paciente))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[-2].documentoId").value(v1))
                .andExpect(jsonPath("$[-1].documentoId").value(v2));
        mockMvc.perform(get("/api/documentos-legais/vigentes"))
                .andExpect(jsonPath("$[?(@.tipo == 'TERMOS_DE_USO')].id").value(hasItem((int) v2)))
                .andExpect(jsonPath("$[*].id", not(hasItem((int) v1))));
        assertThat(jdbc.queryForObject("select count(*) from consultas where paciente_id = ? and status = 'AGENDADA'",
                Integer.class, paciente)).isEqualTo(4);
    }

    @Test
    void reagendamentoDeConsultaExistenteNaoExigeNovoAceite() throws Exception {
        long medico = criarMedico();
        long paciente = criarPaciente();
        long consulta = idDe(agendar(paciente, medico, daquiADias(31, 9, 0)).andExpect(status().isCreated()));

        ativar(cadastrarDocumento(POLITICA)).andExpect(status().isOk());

        mockMvc.perform(post("/api/consultas/{id}/reagendamento", consulta).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"novoInicio\":\"%s\"}".formatted(daquiADias(31, 10, 0))))
                .andExpect(status().is2xxSuccessful());
    }

    @Test
    void hashCalculadoNaAplicacaoEhIgualAoDoBancoEEhCopiadoNoAceite() throws Exception {
        int n = DadosFicticios.proximo();
        String conteudo = "Política de privacidade fictícia nº " + n + "\nAcentuação: ação, coração, pé, Ñ, €, 漢字.\n";
        long documento = cadastrarDocumento(POLITICA, "hash-" + n, conteudo);

        mockMvc.perform(get("/api/documentos-legais/{id}", documento))
                .andExpect(jsonPath("$.hashSha256").value(DocumentoLegal.sha256(conteudo)))
                .andExpect(jsonPath("$.conteudo").value(conteudo));
        Map<String, Object> linha = jdbc.queryForMap("""
                select hash_sha256, encode(sha256(convert_to(conteudo, 'UTF8')), 'hex') as calculado
                from documentos_legais where id = ?""", documento);
        assertThat(linha.get("hash_sha256")).isEqualTo(DocumentoLegal.sha256(conteudo)).isEqualTo(linha.get("calculado"));

        ativar(documento).andExpect(status().isOk());
        long paciente = criarPaciente();
        assertThat(jdbc.queryForObject("select hash_sha256 from aceites_documentos_legais where paciente_id = ? "
                + "and documento_id = ?", String.class, paciente, documento)).isEqualTo(DocumentoLegal.sha256(conteudo));
    }

    @Test
    void bancoRecusaHashQueNaoCorrespondeAoConteudo() {
        assertThatThrownBy(() -> jdbc.update("""
                insert into documentos_legais (tipo, versao, titulo, conteudo, hash_sha256, criado_em)
                values ('TERMOS_DE_USO', 'adulterada', 'Fictício', 'texto', ?, now())""",
                DocumentoLegal.sha256("outro texto")))
                .hasMessageContaining("ck_documentos_legais_hash");
    }

    @Test
    void aceitesNaoPodemSerAlteradosNemExcluidos() throws Exception {
        long documento = cadastrarDocumento(TERMOS);
        ativar(documento).andExpect(status().isOk());
        long paciente = criarPaciente();
        Long aceite = jdbc.queryForObject("select id from aceites_documentos_legais where paciente_id = ? "
                + "and documento_id = ?", Long.class, paciente, documento);

        assertThatThrownBy(() -> jdbc.update("update aceites_documentos_legais set aceito_em = now() - interval '1 day' "
                + "where id = ?", aceite)).hasMessageContaining("não podem ser alterados nem excluídos");
        assertThatThrownBy(() -> jdbc.update("delete from aceites_documentos_legais where id = ?", aceite))
                .hasMessageContaining("não podem ser alterados nem excluídos");
        assertThatThrownBy(() -> jdbc.execute("truncate aceites_documentos_legais"))
                .hasMessageContaining("não podem ser alterados nem excluídos");
        // nem indiretamente, excluindo o paciente
        assertThatThrownBy(() -> jdbc.update("delete from pacientes where id = ?", paciente))
                .hasMessageContaining("aceites_documentos_legais");
        assertThat(jdbc.queryForObject("select count(*) from aceites_documentos_legais where id = ?",
                Integer.class, aceite)).isEqualTo(1);
    }

    @Test
    void documentosNaoPodemSerAlteradosNemExcluidos() throws Exception {
        long documento = cadastrarDocumento(TERMOS);

        assertThatThrownBy(() -> jdbc.update("update documentos_legais set titulo = 'Outro' where id = ?", documento))
                .hasMessageContaining("não podem ser alterados");
        assertThatThrownBy(() -> jdbc.update("delete from documentos_legais where id = ?", documento))
                .hasMessageContaining("não podem ser excluídos");

        ativar(documento).andExpect(status().isOk());
        assertThatThrownBy(() -> jdbc.update("update documentos_legais set vigente_desde = vigente_desde + "
                + "interval '1 day' where id = ?", documento)).hasMessageContaining("não podem ser alterados");
        ativar(documento).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("já foi ativada")));
    }

    @Test
    void versaoOuConteudoRepetidosNoMesmoTipoRetornam409() throws Exception {
        int n = DadosFicticios.proximo();
        String corpo = """
                {"tipo":"TERMOS_DE_USO","versao":"%s","titulo":"Fictício","conteudo":"%s"}""";
        postJson("/api/documentos-legais", corpo.formatted("dup-" + n, "conteúdo A " + n)).andExpect(status().isCreated());

        postJson("/api/documentos-legais", corpo.formatted("dup-" + n, "conteúdo B " + n))
                .andExpect(status().isConflict());
        postJson("/api/documentos-legais", corpo.formatted("dup2-" + n, "conteúdo A " + n))
                .andExpect(status().isConflict());
        // o mesmo texto e a mesma versão podem existir em outro tipo
        postJson("/api/documentos-legais", corpo.replace("TERMOS_DE_USO", POLITICA).formatted("dup-" + n,
                "conteúdo A " + n)).andExpect(status().isCreated());
    }

    @Test
    void vigenciaFuturaSoPassaAExigirAceiteQuandoChega() throws Exception {
        long medico = criarMedico();
        long semAceite = criarPaciente();
        long comAceiteAntecipado = criarPaciente();
        long documento = cadastrarDocumento(TERMOS);
        OffsetDateTime vigencia = OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(3).truncatedTo(ChronoUnit.MILLIS);

        mockMvc.perform(post("/api/documentos-legais/{id}/ativacao", documento)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"vigenteDesde\":\"%s\"}".formatted(vigencia)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.situacao").value("PROGRAMADA"));
        // outra versão não pode entrar em vigor antes da programada
        long outra = cadastrarDocumento(TERMOS);
        ativar(outra).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(containsString("posterior à da última versão ativada")));

        aceitar(comAceiteAntecipado, documento).andExpect(status().isCreated());
        agendar(semAceite, medico, daquiADias(32, 9, 0)).andExpect(status().isCreated());

        esperarAte(vigencia.plusNanos(200_000_000));

        mockMvc.perform(get("/api/documentos-legais/{id}", documento)).andExpect(jsonPath("$.situacao").value("VIGENTE"));
        agendar(semAceite, medico, daquiADias(32, 10, 0)).andExpect(status().isUnprocessableContent());
        agendar(comAceiteAntecipado, medico, daquiADias(32, 11, 0)).andExpect(status().isCreated());
        aceitarDocumentosVigentes(semAceite);
        agendar(semAceite, medico, daquiADias(32, 10, 0)).andExpect(status().isCreated());
    }

    @Test
    void vigenciaNoPassadoRetorna422() throws Exception {
        long documento = cadastrarDocumento(POLITICA);

        mockMvc.perform(post("/api/documentos-legais/{id}/ativacao", documento)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"vigenteDesde\":\"2020-01-01T00:00:00Z\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("A vigência não pode começar no passado"));
        mockMvc.perform(get("/api/documentos-legais/{id}", documento)).andExpect(jsonPath("$.situacao").value("RASCUNHO"));
    }

    @Test
    void listagemFiltraPorTipoERecursosInexistentesRetornam404() throws Exception {
        long documento = cadastrarDocumento(POLITICA);

        String pagina = mockMvc.perform(get("/api/documentos-legais").param("tipo", POLITICA).param("size", "100"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> tipos = JsonPath.read(pagina, "$.conteudo[*].tipo");
        assertThat(tipos).isNotEmpty().containsOnly(POLITICA);
        assertThat(JsonPath.<List<Integer>>read(pagina, "$.conteudo[*].id")).contains((int) documento);

        mockMvc.perform(get("/api/documentos-legais/{id}", Long.MAX_VALUE)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/pacientes/{id}/aceites/pendencias", Long.MAX_VALUE)).andExpect(status().isNotFound());
        aceitar(Long.MAX_VALUE, documento).andExpect(status().isNotFound());
        aceitar(criarPaciente(), Long.MAX_VALUE).andExpect(status().isNotFound());
    }

    @Test
    void swaggerDocumentaOsEndpointsDeDocumentosLegaisEAceites() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/documentos-legais'].post").exists())
                .andExpect(jsonPath("$.paths['/api/documentos-legais/{id}/ativacao'].post").exists())
                .andExpect(jsonPath("$.paths['/api/documentos-legais/vigentes'].get").exists())
                .andExpect(jsonPath("$.paths['/api/pacientes/{pacienteId}/aceites'].post").exists())
                .andExpect(jsonPath("$.paths['/api/pacientes/{pacienteId}/aceites/pendencias'].get").exists())
                .andExpect(jsonPath("$.components.schemas.DocumentoLegalResponse.properties.hashSha256").exists());
    }

    private static void esperarAte(OffsetDateTime instante) throws InterruptedException {
        long espera = ChronoUnit.MILLIS.between(OffsetDateTime.now(ZoneOffset.UTC), instante);
        if (espera > 0) {
            Thread.sleep(espera);
        }
    }
}
