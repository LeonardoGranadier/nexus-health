package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.dto.PacienteRequest;
import com.exemplo.agendamento.dto.AcessoCompletoRequest;
import com.exemplo.agendamento.dto.AuditoriaPacienteResponse;
import com.exemplo.agendamento.dto.AtualizarPacienteRequest;
import com.exemplo.agendamento.dto.PacienteResponse;
import com.exemplo.agendamento.dto.PaginaResponse;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.PacienteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/pacientes")
@Tag(name = "Pacientes")
public class PacienteController {

    private final PacienteService service;

    public PacienteController(PacienteService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Cadastra um paciente", description = "Perfis: ADMIN e RECEPCAO.")
    public ResponseEntity<PacienteResponse> cadastrar(@Valid @RequestBody PacienteRequest request,
                                                       @AuthenticationPrincipal UsuarioLogado usuario) {
        PacienteResponse criado = service.cadastrar(request, usuario);
        var uri = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(criado.id()).toUri();
        return ResponseEntity.created(uri).body(criado);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Busca paciente (dados mascarados para a equipe)",
            description = "O próprio PACIENTE vê dados completos. A leitura é auditada.")
    public PacienteResponse buscar(@PathVariable Long id, @AuthenticationPrincipal UsuarioLogado usuario) {
        usuario.exigirAcessoAoPaciente(id);
        return service.buscar(id, usuario);
    }

    @PostMapping("/{id}/dados-completos")
    @Operation(summary = "Acesso justificado e auditado aos dados completos (ADMIN, RECEPCAO)")
    public ResponseEntity<PacienteResponse> dadosCompletos(@PathVariable Long id,
            @Valid @RequestBody AcessoCompletoRequest request, @AuthenticationPrincipal UsuarioLogado usuario) {
        return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                .body(service.dadosCompletos(id, request.motivo(), usuario));
    }

    @GetMapping("/{id}/auditoria")
    @Operation(summary = "Lista trilha de auditoria do paciente (somente ADMIN)")
    public PaginaResponse<AuditoriaPacienteResponse> auditoria(@PathVariable Long id,
            @PageableDefault(size = 20) Pageable pageable, @AuthenticationPrincipal UsuarioLogado usuario) {
        return PaginaResponse.de(service.auditoria(id, pageable, usuario));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Atualiza cadastro sem alterar CPF ou login (ADMIN, RECEPCAO)")
    public PacienteResponse atualizar(@PathVariable Long id, @Valid @RequestBody AtualizarPacienteRequest request,
                                      @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.atualizar(id, request, usuario);
    }

    @GetMapping
    @Operation(summary = "Lista pacientes (paginado, com CPF, e-mail e telefone mascarados)",
            description = "Perfis: ADMIN e RECEPCAO.")
    public PaginaResponse<PacienteResponse> listar(
            @PageableDefault(size = 20, sort = "nome", direction = Sort.Direction.ASC) Pageable pageable,
            @AuthenticationPrincipal UsuarioLogado usuario) {
        return PaginaResponse.de(service.listar(pageable, usuario));
    }
}
