package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.dto.FinanceiroDto.*;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.FinanceiroService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import java.time.OffsetDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/financeiro")
@Tag(name="Financeiro",description="Registro interno; não movimenta dinheiro real")
public class FinanceiroController {
    private final FinanceiroService s;
    public FinanceiroController(FinanceiroService s){this.s=s;}
    @PostMapping("/procedimentos") @ResponseStatus(HttpStatus.CREATED)
    public Procedimento procedimento(@Valid @RequestBody ProcedimentoRequest r,@AuthenticationPrincipal UsuarioLogado u){return s.criarProcedimento(r,u);}
    @GetMapping("/procedimentos")
    public List<Procedimento> procedimentos(@AuthenticationPrincipal UsuarioLogado u){return s.procedimentos(u);}
    @PostMapping("/cobrancas") @ResponseStatus(HttpStatus.CREATED)
    public Cobranca gerar(@Valid @RequestBody CobrancaRequest r,@AuthenticationPrincipal UsuarioLogado u){return s.gerar(r,u);}
    @GetMapping("/cobrancas")
    public List<Cobranca> listar(@RequestParam(defaultValue="0") long apos,@RequestParam(defaultValue="20") int limite,
                                @AuthenticationPrincipal UsuarioLogado u){return s.listar(u,apos,limite);}
    @GetMapping("/cobrancas/{id}")
    public Cobranca buscar(@PathVariable Long id,@AuthenticationPrincipal UsuarioLogado u){return s.buscar(id,u);}
    @PostMapping("/cobrancas/{id}/pagamentos")
    public Movimento pagar(@PathVariable Long id,@Valid @RequestBody PagamentoRequest r,@AuthenticationPrincipal UsuarioLogado u){return s.pagar(id,r,u);}
    @PostMapping("/cobrancas/{id}/descontos")
    public Movimento descontar(@PathVariable Long id,@Valid @RequestBody AjusteRequest r,@AuthenticationPrincipal UsuarioLogado u){return s.descontar(id,r,u);}
    @PostMapping("/cobrancas/{id}/pagamentos/{pagamento}/estornos")
    public Movimento estornar(@PathVariable Long id,@PathVariable Long pagamento,@Valid @RequestBody AjusteRequest r,
                              @AuthenticationPrincipal UsuarioLogado u){return s.estornar(id,pagamento,r,u);}
    @GetMapping("/cobrancas/{id}/movimentos")
    public List<Movimento> movimentos(@PathVariable Long id,@AuthenticationPrincipal UsuarioLogado u){return s.movimentos(id,u);}
    @PostMapping("/despesas")
    public Movimento despesa(@Valid @RequestBody DespesaRequest r,@AuthenticationPrincipal UsuarioLogado u){return s.despesa(r,u);}
    @PostMapping("/caixas") @ResponseStatus(HttpStatus.CREATED)
    public Caixa abrir(@Valid @RequestBody CaixaRequest r,@AuthenticationPrincipal UsuarioLogado u){return s.abrir(r,u);}
    @GetMapping("/caixas/{id}")
    public Caixa caixa(@PathVariable Long id,@AuthenticationPrincipal UsuarioLogado u){return s.consultarCaixa(id,u);}
    @PostMapping("/caixas/{id}/fechamento")
    public Caixa fechar(@PathVariable Long id,@AuthenticationPrincipal UsuarioLogado u){return s.fechar(id,u);}
    @GetMapping("/relatorio")
    public Relatorio relatorio(@RequestParam OffsetDateTime de,@RequestParam OffsetDateTime ate,
                               @AuthenticationPrincipal UsuarioLogado u){return s.relatorio(de,ate,u);}
}
