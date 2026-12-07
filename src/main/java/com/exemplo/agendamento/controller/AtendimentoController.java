package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.dto.AtendimentoResponse;
import com.exemplo.agendamento.dto.CancelarAtendimentoRequest;
import com.exemplo.agendamento.dto.FilaResponse;
import com.exemplo.agendamento.dto.HistoricoStatusAtendimentoResponse;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.AtendimentoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api")
@Tag(name = "Atendimentos", description = "Check-in, fila do médico no dia e etapas do atendimento "
        + "(AGENDADO → AGUARDANDO → CHAMADO → EM_ATENDIMENTO → FINALIZADO; saídas CANCELADO e NAO_COMPARECEU)")
public class AtendimentoController {

    private final AtendimentoService service;

    public AtendimentoController(AtendimentoService service) {
        this.service = service;
    }

    @PostMapping("/consultas/{id}/check-in")
    @Operation(summary = "Faz o check-in do paciente e o coloca na fila do médico",
            description = "Permitido de 1 hora antes do início até o fim do horário da consulta. "
                    + "409 se a consulta já tiver check-in; 422 se estiver cancelada ou fora da janela. "
                    + "Perfis: ADMIN e RECEPCAO.")
    public ResponseEntity<AtendimentoResponse> checkin(@PathVariable Long id,
                                                       @AuthenticationPrincipal UsuarioLogado usuario) {
        AtendimentoResponse criado = service.checkin(id, usuario);
        var uri = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/atendimentos/{id}").buildAndExpand(criado.id()).toUri();
        return ResponseEntity.created(uri).body(criado);
    }

    @GetMapping("/medicos/{id}/fila")
    @Operation(summary = "Fila de atendimento do médico no dia",
            description = "Ordenada pelo horário da consulta e, no empate, pela hora do check-in. Sem data, hoje "
                    + "(fuso APP_TIMEZONE). Por padrão só AGUARDANDO, CHAMADO e EM_ATENDIMENTO; incluirEncerrados "
                    + "traz FINALIZADO, CANCELADO e NAO_COMPARECEU, e incluirAgendados as consultas do dia ainda sem "
                    + "check-in (AGENDADO). pendentesAnteriores lista atendimentos ativos de dias anteriores. "
                    + "Cada item traz tempoEsperaMinutos e duracaoMinutos. "
                    + "Perfis: ADMIN, RECEPCAO e o próprio MEDICO.")
    public FilaResponse fila(@PathVariable Long id,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                             LocalDate data,
                             @RequestParam(defaultValue = "false") boolean incluirEncerrados,
                             @RequestParam(defaultValue = "false") boolean incluirAgendados,
                             @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.fila(id, data, incluirEncerrados, incluirAgendados, usuario);
    }

    @PostMapping("/medicos/{id}/fila/chamar-proximo")
    @Operation(summary = "Chama o próximo paciente da fila do médico (AGUARDANDO → CHAMADO)",
            description = "Pega o primeiro AGUARDANDO do dia (sem data, hoje): consulta mais cedo e, no empate, "
                    + "check-in mais antigo. 409 se o médico já tiver paciente chamado ou em atendimento; "
                    + "422 se ninguém estiver aguardando. "
                    + "Perfis: ADMIN, RECEPCAO e o próprio MEDICO.")
    public AtendimentoResponse chamarProximo(@PathVariable Long id,
                                             @RequestParam(required = false)
                                             @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data,
                                             @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.chamarProximo(id, data, usuario);
    }

    @GetMapping("/atendimentos/{id}")
    @Operation(summary = "Busca um atendimento")
    public AtendimentoResponse buscar(@PathVariable Long id, @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.buscar(id, usuario);
    }

    @GetMapping("/atendimentos/{id}/historico")
    @Operation(summary = "Mudanças de status do atendimento, do check-in à mais recente")
    public List<HistoricoStatusAtendimentoResponse> historico(@PathVariable Long id,
                                                              @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.historico(id, usuario);
    }

    @PostMapping("/atendimentos/{id}/chamar")
    @Operation(summary = "Chama o paciente (AGUARDANDO → CHAMADO)")
    public AtendimentoResponse chamar(@PathVariable Long id, @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.chamar(id, usuario);
    }

    @PostMapping("/atendimentos/{id}/iniciar")
    @Operation(summary = "Inicia o atendimento (CHAMADO → EM_ATENDIMENTO)",
            description = "409 se o médico já estiver com outro paciente em atendimento.")
    public AtendimentoResponse iniciar(@PathVariable Long id, @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.iniciar(id, usuario);
    }

    @PostMapping("/atendimentos/{id}/finalizar")
    @Operation(summary = "Finaliza o atendimento (EM_ATENDIMENTO → FINALIZADO)")
    public AtendimentoResponse finalizar(@PathVariable Long id, @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.finalizar(id, usuario);
    }

    @PostMapping("/atendimentos/{id}/nao-compareceu")
    @Operation(summary = "Registra que o paciente chamado não compareceu (CHAMADO → NAO_COMPARECEU)")
    public AtendimentoResponse naoCompareceu(@PathVariable Long id, @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.registrarNaoComparecimento(id, usuario);
    }

    @PostMapping("/atendimentos/{id}/cancelar")
    @Operation(summary = "Tira o paciente da fila antes do atendimento (AGUARDANDO ou CHAMADO → CANCELADO)",
            description = "Cancela também a consulta na mesma transação; o motivo é obrigatório.")
    public AtendimentoResponse cancelar(@PathVariable Long id, @Valid @RequestBody CancelarAtendimentoRequest request,
                                        @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.cancelar(id, request, usuario);
    }
}
