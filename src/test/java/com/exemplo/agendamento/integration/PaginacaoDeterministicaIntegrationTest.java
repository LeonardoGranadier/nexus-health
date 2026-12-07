package com.exemplo.agendamento.integration;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Listagens com empate no critério de ordenação (mesmo nome, mesmo início) precisam de desempate por id:
 * percorrendo todas as páginas, nenhum item pode se repetir nem sumir.
 */
class PaginacaoDeterministicaIntegrationTest extends IntegracaoBase {

    private static final String NOME_MEDICO = "Dra. Médica Fictícia";
    private static final String NOME_PACIENTE = "Paciente Fictício";

    /** Resultado da varredura de todas as páginas: itens na ordem em que vieram e o total informado pela API. */
    private record Varredura(List<Map<String, Object>> itens, long totalElementos) {

        List<Long> ids() {
            return itens.stream().map(i -> ((Number) i.get("id")).longValue()).toList();
        }

        List<Long> idsComNome(String nome) {
            return itens.stream()
                    .filter(i -> nome.equals(i.get("nome")))
                    .map(i -> ((Number) i.get("id")).longValue())
                    .toList();
        }
    }

    private Varredura percorrerPaginas(IntFunction<MockHttpServletRequestBuilder> requisicaoDaPagina)
            throws Exception {
        List<Map<String, Object>> itens = new ArrayList<>();
        long totalElementos = -1;
        boolean ultima = false;
        for (int pagina = 0; !ultima; pagina++) {
            String json = mockMvc.perform(requisicaoDaPagina.apply(pagina))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            List<Map<String, Object>> conteudo = JsonPath.read(json, "$.conteudo[*]");
            itens.addAll(conteudo);
            Number total = JsonPath.read(json, "$.totalElementos");
            totalElementos = total.longValue();
            Boolean ultimaPagina = JsonPath.read(json, "$.ultima");
            ultima = ultimaPagina;
            assertThat(pagina).as("limite de segurança de páginas").isLessThan(10_000);
        }
        return new Varredura(itens, totalElementos);
    }

    @Test
    void listagemDeMedicosComNomesIguaisNaoRepeteNemPulaItens() throws Exception {
        List<Long> criados = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            criados.add(criarMedico());
        }

        Varredura varredura = percorrerPaginas(pagina -> get("/api/medicos")
                .param("page", String.valueOf(pagina)).param("size", "3"));

        List<Long> ids = varredura.ids();
        assertThat(ids).doesNotHaveDuplicates();
        assertThat((long) ids.size()).isEqualTo(varredura.totalElementos());
        assertThat(ids).containsAll(criados);
        assertThat(varredura.idsComNome(NOME_MEDICO)).isSorted();
    }

    @Test
    void listagemDePacientesComNomesIguaisNaoRepeteNemPulaItens() throws Exception {
        List<Long> criados = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            criados.add(criarPaciente());
        }

        Varredura varredura = percorrerPaginas(pagina -> get("/api/pacientes")
                .param("page", String.valueOf(pagina)).param("size", "3"));

        List<Long> ids = varredura.ids();
        assertThat(ids).doesNotHaveDuplicates();
        assertThat((long) ids.size()).isEqualTo(varredura.totalElementos());
        assertThat(ids).containsAll(criados);
        assertThat(varredura.idsComNome(NOME_PACIENTE)).isSorted();
    }

    private List<Long> agendarSeisNoMesmoHorario(OffsetDateTime inicio) throws Exception {
        List<Long> criadas = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            criadas.add(idDe(agendar(criarPaciente(), criarMedico(), inicio).andExpect(status().isCreated())));
        }
        return criadas;
    }

    @Test
    void listagemDeConsultasComMesmoInicioDesempataPorId() throws Exception {
        OffsetDateTime inicio = daquiADias(60, 9, 0);
        List<Long> criadas = agendarSeisNoMesmoHorario(inicio);

        Varredura varredura = percorrerPaginas(pagina -> get("/api/consultas")
                .param("de", inicio.toString())
                .param("ate", inicio.plusMinutes(1).toString())
                .param("page", String.valueOf(pagina)).param("size", "2"));

        List<Long> ids = varredura.ids();
        assertThat(ids).doesNotHaveDuplicates();
        assertThat(ids).isSorted();
        assertThat(ids).containsExactlyInAnyOrderElementsOf(criadas);
        assertThat(varredura.totalElementos()).isEqualTo(6);
    }

    @Test
    void ordenacaoExplicitaPorIdERespeitada() throws Exception {
        OffsetDateTime inicio = daquiADias(60, 15, 0);
        List<Long> criadas = agendarSeisNoMesmoHorario(inicio);

        Varredura varredura = percorrerPaginas(pagina -> get("/api/consultas")
                .param("de", inicio.toString())
                .param("ate", inicio.plusMinutes(1).toString())
                .param("sort", "id,desc")
                .param("page", String.valueOf(pagina)).param("size", "2"));

        List<Long> ids = varredura.ids();
        assertThat(ids).doesNotHaveDuplicates();
        assertThat(ids).containsExactlyInAnyOrderElementsOf(criadas);
        assertThat(ids).isSortedAccordingTo((a, b) -> Long.compare(b, a));
    }
}
