package com.exemplo.agendamento.integration;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.support.Disparo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class FinanceiroIntegrationTest extends IntegracaoBase {
    @Autowired JdbcTemplate jdbc;
    private static final String BASE="/api/financeiro";
    private long cobranca(long paciente) throws Exception {
        long consulta=idDe(agendar(paciente,criarMedico(),daquiADias(150,9,0)).andExpect(status().isCreated()));
        long procedimento=idDe(postJson(BASE+"/procedimentos","{\"nome\":\"Procedimento "+UUID.randomUUID()+"\",\"preco\":100.00}")
                .andExpect(status().isCreated()));
        return idDe(postJson(BASE+"/cobrancas","{\"consultaId\":"+consulta+",\"procedimentoId\":"+procedimento+"}")
                .andExpect(status().isCreated()));
    }
    private static String pagamento(UUID chave,String metodo,String valor) {
        return "{\"chave\":\""+chave+"\",\"metodo\":\""+metodo+"\",\"valor\":"+valor+"}";
    }
    private static String ajuste(UUID chave,String valor) {
        return "{\"chave\":\""+chave+"\",\"valor\":"+valor+",\"motivo\":\"Ajuste fictício\"}";
    }
    @Test
    void pagamentoParcialDescontoEstornoEIdempotencia() throws Exception {
        long id=cobranca(criarPaciente());
        String url=BASE+"/cobrancas/"+id;
        UUID chave=UUID.randomUUID();
        String corpo=pagamento(chave,"PIX","60.00");
        long pg=idDe(postJson(url+"/pagamentos",corpo).andExpect(status().isOk()));
        postJson(url+"/pagamentos",corpo).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(pg));
        postJson(url+"/pagamentos",pagamento(chave,"PIX","50")).andExpect(status().isConflict());
        postJson(url+"/descontos",ajuste(UUID.randomUUID(),"40")).andExpect(status().isOk());
        mockMvc.perform(get(url)).andExpect(jsonPath("$.status").value("QUITADA"));
        postJson(url+"/pagamentos/"+pg+"/estornos",ajuste(UUID.randomUUID(),"20")).andExpect(status().isOk());
        mockMvc.perform(get(url)).andExpect(jsonPath("$.saldo").value(20.0));
        postJson(url+"/pagamentos/"+pg+"/estornos",ajuste(UUID.randomUUID(),"41")).andExpect(status().isUnprocessableContent());
        assertThatThrownBy(()->jdbc.update("delete from movimentos_financeiros where id=?",pg))
                .hasMessageContaining("somente inserção");
    }
    @Test
    void pacienteAcessaSomentePropriaCobrancaERecepcaoNaoDesconta() throws Exception {
        long paciente=criarPaciente(), id=cobranca(paciente);
        var proprio=autenticadoComo(Papel.PACIENTE,paciente,null);
        var outro=autenticadoComo(Papel.PACIENTE,criarPaciente(),null);
        var recepcao=autenticadoComo(Papel.RECEPCAO,null,null);
        proprio.perform(get(BASE+"/cobrancas/"+id)).andExpect(status().isOk());
        outro.perform(get(BASE+"/cobrancas/"+id)).andExpect(status().isNotFound());
        proprio.perform(post(BASE+"/cobrancas/"+id+"/pagamentos").contentType(MediaType.APPLICATION_JSON)
                .content(pagamento(UUID.randomUUID(),"PIX","10"))).andExpect(status().isForbidden());
        recepcao.perform(post(BASE+"/cobrancas/"+id+"/descontos").contentType(MediaType.APPLICATION_JSON)
                .content(ajuste(UUID.randomUUID(),"10"))).andExpect(status().isForbidden());
    }
    @Test
    void concorrenciaNaoPermitePagamentoAcimaDoSaldo() throws Exception {
        long id=cobranca(criarPaciente());
        var respostas=Disparo.disparar(2,i->postJson(BASE+"/cobrancas/"+id+"/pagamentos",pagamento(UUID.randomUUID(),"PIX","70")));
        assertThat(respostas.stream().map(Disparo.Resposta::status).toList()).containsExactlyInAnyOrder(200,422);
        mockMvc.perform(get(BASE+"/cobrancas/"+id)).andExpect(jsonPath("$.saldo").value(30.0));
    }
    @Test
    void caixaRegistraEntradasSaidasEFecha() throws Exception {
        long id=cobranca(criarPaciente());
        long caixa=idDe(postJson(BASE+"/caixas","{\"saldoInicial\":20}").andExpect(status().isCreated()));
        try {
            postJson(BASE+"/cobrancas/"+id+"/pagamentos",pagamento(UUID.randomUUID(),"DINHEIRO","50")).andExpect(status().isOk());
            postJson(BASE+"/despesas","{\"chave\":\""+UUID.randomUUID()+"\",\"metodo\":\"DINHEIRO\",\"valor\":10,\"motivo\":\"Despesa fictícia\"}")
                    .andExpect(status().isOk());
            mockMvc.perform(get(BASE+"/caixas/"+caixa)).andExpect(jsonPath("$.saldo").value(60.0));
        } finally {
            postJson(BASE+"/caixas/"+caixa+"/fechamento","{}").andExpect(status().isOk());
        }
        postJson(BASE+"/cobrancas/"+id+"/pagamentos",pagamento(UUID.randomUUID(),"DINHEIRO","10"))
                .andExpect(status().isUnprocessableContent());
    }
}
