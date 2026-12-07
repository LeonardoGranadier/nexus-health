package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.dto.MedicoRequest;
import com.exemplo.agendamento.dto.MedicoResponse;
import com.exemplo.agendamento.dto.PaginaResponse;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.MedicoService;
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

import java.util.Objects;

@RestController
@RequestMapping("/api/medicos")
@Tag(name = "Médicos")
public class MedicoController {

    private final MedicoService service;

    public MedicoController(MedicoService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Cadastra um médico", description = "Perfil: ADMIN.")
    public ResponseEntity<MedicoResponse> cadastrar(@Valid @RequestBody MedicoRequest request) {
        MedicoResponse criado = service.cadastrar(request);
        var uri = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(criado.id()).toUri();
        return ResponseEntity.created(uri).body(criado);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Busca um médico pelo id",
            description = "E-mail completo para ADMIN, RECEPCAO e o próprio médico; mascarado para os demais.")
    public MedicoResponse buscar(@PathVariable Long id, @AuthenticationPrincipal UsuarioLogado usuario) {
        MedicoResponse medico = service.buscar(id);
        boolean dadosCompletos = usuario.ehEquipe() || (usuario.ehMedico() && Objects.equals(usuario.medicoId(), id));
        return dadosCompletos ? medico : medico.mascarado();
    }

    @GetMapping
    @Operation(summary = "Lista médicos (paginado, com e-mail mascarado)")
    public PaginaResponse<MedicoResponse> listar(
            @PageableDefault(size = 20, sort = "nome", direction = Sort.Direction.ASC) Pageable pageable) {
        return PaginaResponse.de(service.listar(pageable));
    }
}
