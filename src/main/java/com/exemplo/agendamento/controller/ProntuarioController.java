package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.dto.*;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.ProntuarioService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@Tag(name = "Prontuário eletrônico", description = "Registros clínicos imutáveis e acesso auditado")
public class ProntuarioController {
    private final ProntuarioService service;

    public ProntuarioController(ProntuarioService service) {
        this.service = service;
    }

    @PostMapping("/atendimentos/{id}/prontuario")
    @Operation(summary = "Registra evolução definitiva do atendimento (somente médico responsável)")
    public ResponseEntity<RegistroProntuarioResponse> registrar(@PathVariable Long id,
            @Valid @RequestBody EvolucaoProntuarioRequest pedido, @AuthenticationPrincipal UsuarioLogado usuario) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(service.registrar(id, pedido, usuario));
    }

    @PostMapping("/prontuarios/{id}/adendos")
    @Operation(summary = "Acrescenta adendo à evolução original (somente médico autor)")
    public ResponseEntity<RegistroProntuarioResponse> adendo(@PathVariable Long id,
            @Valid @RequestBody AdendoProntuarioRequest pedido, @AuthenticationPrincipal UsuarioLogado usuario) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(service.adendo(id, pedido, usuario));
    }

    @GetMapping("/pacientes/{id}/prontuario")
    @Operation(summary = "Consulta histórico clínico próprio ou com vínculo assistencial")
    public ResponseEntity<PaginaResponse<RegistroProntuarioResponse>> listar(@PathVariable Long id,
            @PageableDefault(size = 20) Pageable pageable, @AuthenticationPrincipal UsuarioLogado usuario) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(PaginaResponse.de(service.listar(id, pageable, usuario)));
    }

    @PostMapping("/pacientes/{id}/prontuario/acesso-administrativo")
    @Operation(summary = "Consulta administrativa justificada e auditada (somente ADMIN)")
    public ResponseEntity<PaginaResponse<RegistroProntuarioResponse>> acessoAdministrativo(@PathVariable Long id,
            @Valid @RequestBody AcessoCompletoRequest pedido, @PageableDefault(size = 20) Pageable pageable,
            @AuthenticationPrincipal UsuarioLogado usuario) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(PaginaResponse.de(service.acessoAdministrativo(id, pedido.motivo(), pageable, usuario)));
    }
}
