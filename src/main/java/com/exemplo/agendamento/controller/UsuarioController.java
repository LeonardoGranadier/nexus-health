package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.dto.PaginaResponse;
import com.exemplo.agendamento.dto.UsuarioRequest;
import com.exemplo.agendamento.dto.UsuarioResponse;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.UsuarioService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/usuarios")
@Tag(name = "Usuários", description = "Gestão de usuários e papéis (somente ADMIN)")
public class UsuarioController {

    private final UsuarioService service;

    public UsuarioController(UsuarioService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Cadastra um usuário",
            description = "PACIENTE exige pacienteId e MEDICO exige medicoId (um usuário por cadastro); "
                    + "ADMIN e RECEPCAO não têm vínculo. A senha é guardada com BCrypt.")
    public ResponseEntity<UsuarioResponse> criar(@Valid @RequestBody UsuarioRequest request) {
        UsuarioResponse criado = service.criar(request);
        var uri = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(criado.id()).toUri();
        return ResponseEntity.created(uri).body(criado);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Busca um usuário pelo id")
    public UsuarioResponse buscar(@PathVariable Long id) {
        return service.buscar(id);
    }

    @GetMapping
    @Operation(summary = "Lista usuários (paginado, com e-mail mascarado)")
    public PaginaResponse<UsuarioResponse> listar(
            @PageableDefault(size = 20, sort = "email", direction = Sort.Direction.ASC) Pageable pageable) {
        return PaginaResponse.de(service.listar(pageable));
    }

    @PostMapping("/{id}/desativacao")
    @Operation(summary = "Desativa um usuário e encerra as sessões dele",
            description = "422 ao tentar desativar o próprio usuário.")
    public UsuarioResponse desativar(@PathVariable Long id, @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.desativar(id, usuario);
    }

    @PostMapping("/{id}/reativacao")
    @Operation(summary = "Reativa um usuário")
    public UsuarioResponse reativar(@PathVariable Long id) {
        return service.reativar(id);
    }
}
