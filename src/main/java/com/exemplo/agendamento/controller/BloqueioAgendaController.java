package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.dto.BloqueioRequest;
import com.exemplo.agendamento.dto.BloqueioResponse;
import com.exemplo.agendamento.dto.FeriasRequest;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.BloqueioAgendaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
@RequestMapping("/api/medicos/{id}")
@Tag(name = "Disponibilidade médica")
public class BloqueioAgendaController {

    private static final String CONFLITO = " 409 se o período cruzar consultas já agendadas (ids em 'consultas'): "
            + "remarque ou cancele antes. Perfis: ADMIN, RECEPCAO e o próprio MEDICO.";

    private final BloqueioAgendaService service;

    public BloqueioAgendaController(BloqueioAgendaService service) {
        this.service = service;
    }

    @PostMapping("/bloqueios")
    @Operation(summary = "Bloqueia um período da agenda do médico", description = "Intervalo [inicio, fim)." + CONFLITO)
    public ResponseEntity<BloqueioResponse> bloquear(@PathVariable Long id,
                                                     @Valid @RequestBody BloqueioRequest request,
                                                     @AuthenticationPrincipal UsuarioLogado usuario) {
        return criado(service.bloquear(id, request, usuario));
    }

    @PostMapping("/ferias")
    @Operation(summary = "Registra férias do médico (dias inteiros)",
            description = "Do início de dataInicio ao fim de dataFim, no fuso da aplicação." + CONFLITO)
    public ResponseEntity<BloqueioResponse> ferias(@PathVariable Long id, @Valid @RequestBody FeriasRequest request,
                                                   @AuthenticationPrincipal UsuarioLogado usuario) {
        return criado(service.registrarFerias(id, request, usuario));
    }

    @GetMapping("/bloqueios")
    @Operation(summary = "Lista bloqueios e férias do médico que cruzam o período",
            description = "Padrão: de hoje até um ano depois. Perfis: ADMIN, RECEPCAO e o próprio MEDICO.")
    public List<BloqueioResponse> listar(
            @PathVariable Long id,
            @Parameter(example = "2030-01-01") @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
            @Parameter(example = "2030-12-31") @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate,
            @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.listar(id, de, ate, usuario);
    }

    @DeleteMapping("/bloqueios/{bloqueioId}")
    @Operation(summary = "Remove um bloqueio ou férias (libera os horários)",
            description = "Perfis: ADMIN, RECEPCAO e o próprio MEDICO.")
    public ResponseEntity<Void> remover(@PathVariable Long id, @PathVariable Long bloqueioId,
                                        @AuthenticationPrincipal UsuarioLogado usuario) {
        service.remover(id, bloqueioId, usuario);
        return ResponseEntity.noContent().build();
    }

    private static ResponseEntity<BloqueioResponse> criado(BloqueioResponse bloqueio) {
        var uri = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/medicos/{id}/bloqueios/{bloqueioId}")
                .buildAndExpand(bloqueio.medicoId(), bloqueio.id()).toUri();
        return ResponseEntity.created(uri).body(bloqueio);
    }
}
