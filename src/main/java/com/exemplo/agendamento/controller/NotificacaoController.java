package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.domain.EstadoNotificacao;
import com.exemplo.agendamento.dto.*;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.NotificacaoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notificacoes")
@Tag(name = "Notificações")
public class NotificacaoController {
    private final NotificacaoService service;
    public NotificacaoController(NotificacaoService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "Notificações do próprio paciente")
    public ResponseEntity<PaginaResponse<NotificacaoResponse>> listar(
            @RequestParam(defaultValue = "false") boolean somenteNaoLidas,
            @PageableDefault(size = 20) Pageable pageable, @AuthenticationPrincipal UsuarioLogado usuario) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(PaginaResponse.de(service.listar(somenteNaoLidas, pageable, usuario)));
    }

    @PatchMapping("/{id}/lida")
    @Operation(summary = "Marca notificação própria como lida (idempotente)")
    public ResponseEntity<Void> lida(@PathVariable Long id, @AuthenticationPrincipal UsuarioLogado usuario) {
        service.marcarLida(id, usuario);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/envios")
    @Operation(summary = "Acompanha a fila de envio interno (ADMIN)")
    public ResponseEntity<PaginaResponse<EnvioNotificacaoResponse>> envios(
            @RequestParam(required = false) EstadoNotificacao estado,
            @PageableDefault(size = 20) Pageable pageable, @AuthenticationPrincipal UsuarioLogado usuario) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(PaginaResponse.de(service.envios(estado, pageable, usuario)));
    }
}
