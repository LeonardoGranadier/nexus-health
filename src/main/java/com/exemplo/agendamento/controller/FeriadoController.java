package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.dto.FeriadoRequest;
import com.exemplo.agendamento.dto.FeriadoResponse;
import com.exemplo.agendamento.service.FeriadoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/api/feriados")
@Tag(name = "Disponibilidade médica")
public class FeriadoController {

    private final FeriadoService service;

    public FeriadoController(FeriadoService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Cadastra um feriado (vale para todos os médicos com agenda configurada)",
            description = "O dia inteiro fica indisponível para novos agendamentos. Consultas já agendadas no dia "
                    + "são mantidas e voltam em consultasAfetadas. 409 se já houver feriado na data; "
                    + "422 para data passada. Perfil: ADMIN.")
    public ResponseEntity<FeriadoResponse> cadastrar(@Valid @RequestBody FeriadoRequest request) {
        FeriadoResponse criado = service.cadastrar(request);
        var uri = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(criado.id()).toUri();
        return ResponseEntity.created(uri).body(criado);
    }

    @GetMapping
    @Operation(summary = "Lista feriados do período (padrão: de hoje até um ano depois)",
            description = "Todos os perfis.")
    public List<FeriadoResponse> listar(
            @Parameter(example = "2030-01-01") @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
            @Parameter(example = "2030-12-31") @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate) {
        return service.listar(de, ate);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Remove um feriado", description = "Perfil: ADMIN.")
    public ResponseEntity<Void> remover(@PathVariable Long id) {
        service.remover(id);
        return ResponseEntity.noContent().build();
    }
}
