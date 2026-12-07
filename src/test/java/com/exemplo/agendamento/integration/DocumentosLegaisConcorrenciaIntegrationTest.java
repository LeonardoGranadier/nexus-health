package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.support.Disparo;
import com.exemplo.agendamento.support.Disparo.Resposta;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

import static com.exemplo.agendamento.support.Disparo.afirmarSemErroDoServidor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Requisições simultâneas envolvendo aceites, ativação de versões e agendamentos
 * (liberadas juntas por um latch).
 */
class DocumentosLegaisConcorrenciaIntegrationTest extends IntegracaoBase {

    private static final int REQUISICOES = 10;
    private static final String TERMOS = "TERMOS_DE_USO";

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void aceitesSimultaneosDaMesmaVersaoGeramUmUnicoRegistro() throws Exception {
        long documento = cadastrarDocumento(TERMOS);
        ativar(documento).andExpect(status().isOk());
        long paciente = criarPacienteSemAceites();

        List<Resposta> respostas = Disparo.disparar(REQUISICOES, i -> aceitar(paciente, documento));
        List<Integer> statusHttp = respostas.stream().map(Resposta::status).toList();

        afirmarSemErroDoServidor(respostas);
        assertThat(statusHttp).filteredOn(s -> s == 201).hasSize(1);
        assertThat(statusHttp).filteredOn(s -> s == 200).hasSize(REQUISICOES - 1);
        assertThat(jdbc.queryForObject("select count(*) from aceites_documentos_legais where paciente_id = ? "
                + "and documento_id = ?", Integer.class, paciente, documento)).isEqualTo(1);
    }

    @Test
    void ativacoesSimultaneasDaMesmaVersaoSoTemUmSucesso() throws Exception {
        long documento = cadastrarDocumento(TERMOS);

        List<Resposta> respostas = Disparo.disparar(REQUISICOES, i -> ativar(documento));
        List<Integer> statusHttp = respostas.stream().map(Resposta::status).toList();

        afirmarSemErroDoServidor(respostas);
        assertThat(statusHttp).filteredOn(s -> s == 200).hasSize(1);
        assertThat(statusHttp).filteredOn(s -> s == 409).hasSize(REQUISICOES - 1);
        assertThat(respostas).filteredOn(Resposta::conflito)
                .allSatisfy(r -> assertThat(r.detail()).contains("já foi ativada"));
    }

    @Test
    void ativacoesSimultaneasDeVersoesDiferentesDeixamUmaUnicaVersaoEmVigor() throws Exception {
        List<Long> documentos = new ArrayList<>();
        for (int i = 0; i < REQUISICOES; i++) {
            documentos.add(cadastrarDocumento(TERMOS));
        }

        List<Resposta> respostas = Disparo.disparar(REQUISICOES, i -> ativar(documentos.get(i)));

        afirmarSemErroDoServidor(respostas);
        assertThat(respostas).filteredOn(Resposta::sucesso).isNotEmpty();
        // vigências distintas: ativações são serializadas e cada uma é posterior à anterior
        String ids = documentos.stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElseThrow();
        Integer ativados = jdbc.queryForObject("select count(*) from documentos_legais where vigente_desde is not null "
                + "and id in (" + ids + ")", Integer.class);
        Integer vigenciasDistintas = jdbc.queryForObject("select count(distinct vigente_desde) from documentos_legais "
                + "where id in (" + ids + ")", Integer.class);
        assertThat(ativados).isEqualTo(vigenciasDistintas)
                .isEqualTo((int) respostas.stream().filter(Resposta::sucesso).count());
        mockMvc.perform(get("/api/documentos-legais/vigentes"))
                .andExpect(jsonPath("$[?(@.tipo == 'TERMOS_DE_USO')]", hasSize(1)));
    }

    /**
     * Agendamentos de pacientes que não aceitaram a versão nova, disparados junto com a ativação dela:
     * cada agendamento ou termina antes da vigência (201) ou é barrado (422). Nenhuma consulta pode ter sido
     * criada depois da vigência sem o aceite.
     */
    @RepeatedTest(3)
    void ativacaoConcorrenteComAgendamentosNaoDeixaPassarAgendamentoSemAceite() throws Exception {
        long documento = cadastrarDocumento(TERMOS);
        List<Long> pacientes = new ArrayList<>();
        List<Long> medicos = new ArrayList<>();
        for (int i = 0; i < REQUISICOES; i++) {
            pacientes.add(criarPaciente());
            medicos.add(criarMedico());
        }

        // índice 0 ativa a versão nova; os demais agendam (médicos e pacientes distintos, sem conflito de horário)
        List<Resposta> respostas = Disparo.disparar(REQUISICOES, i -> i == 0
                ? ativar(documento)
                : agendar(pacientes.get(i), medicos.get(i), daquiADias(40, 9, 0)));

        afirmarSemErroDoServidor(respostas);
        assertThat(respostas.get(0).status()).isEqualTo(200);
        assertThat(respostas.subList(1, REQUISICOES)).allSatisfy(r -> {
            assertThat(r.status()).isIn(201, 422);
            if (r.status() == 422) {
                assertThat(r.title()).isEqualTo("Aceite de documentos legais pendente");
            }
        });
        Timestamp vigencia = jdbc.queryForObject("select vigente_desde from documentos_legais where id = ?",
                Timestamp.class, documento);
        String ids = pacientes.stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElseThrow();
        Integer criadasDepoisDaVigencia = jdbc.queryForObject("select count(*) from consultas where paciente_id in ("
                + ids + ") and criado_em >= ?", Integer.class, vigencia);
        assertThat(criadasDepoisDaVigencia).isZero();
        Integer criadas = jdbc.queryForObject("select count(*) from consultas where paciente_id in (" + ids + ")",
                Integer.class);
        assertThat(criadas).isEqualTo((int) respostas.stream().filter(r -> r.status() == 201).count());
    }

    /** Aceites da versão atual disparados junto com a ativação da próxima: nenhum aceite posterior à troca. */
    @Test
    void aceiteConcorrenteComNovaVersaoNaoRegistraAceiteDeVersaoSubstituida() throws Exception {
        long atual = cadastrarDocumento(TERMOS);
        ativar(atual).andExpect(status().isOk());
        long proxima = cadastrarDocumento(TERMOS);
        List<Long> pacientes = new ArrayList<>();
        for (int i = 0; i < REQUISICOES; i++) {
            pacientes.add(criarPacienteSemAceites());
        }

        List<Resposta> respostas = Disparo.disparar(REQUISICOES, i -> i == 0
                ? ativar(proxima)
                : aceitar(pacientes.get(i), atual));

        afirmarSemErroDoServidor(respostas);
        assertThat(respostas.get(0).status()).isEqualTo(200);
        assertThat(respostas.subList(1, REQUISICOES)).allSatisfy(r -> assertThat(r.status()).isIn(201, 422));
        Integer depoisDaTroca = jdbc.queryForObject("""
                select count(*) from aceites_documentos_legais a
                where a.documento_id = ? and a.aceito_em >= (select vigente_desde from documentos_legais where id = ?)""",
                Integer.class, atual, proxima);
        assertThat(depoisDaTroca).isZero();
    }
}
