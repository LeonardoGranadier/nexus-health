package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.domain.StatusConsulta;
import com.exemplo.agendamento.dto.AgendarConsultaRequest;
import com.exemplo.agendamento.dto.CancelarConsultaRequest;
import com.exemplo.agendamento.dto.ConsultaResponse;
import com.exemplo.agendamento.dto.PaginaResponse;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.ConsultaService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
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

import java.time.OffsetDateTime;

@RestController
@RequestMapping("/api/consultas")
@Tag(name = "Consultas")
public class ConsultaController {

    private final ConsultaService service;

    public ConsultaController(ConsultaService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Agenda uma consulta de 30 minutos",
            description = "409 se médico ou paciente já tiver consulta sobreposta; 422 se o horário estiver no passado. "
                    + "Perfis: ADMIN e RECEPCAO para qualquer paciente; PACIENTE só para si mesmo.")
    public ResponseEntity<ConsultaResponse> agendar(@Valid @RequestBody AgendarConsultaRequest request,
                                                    @AuthenticationPrincipal UsuarioLogado usuario) {
        ConsultaResponse criada = service.agendar(request, usuario);
        var uri = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(criada.id()).toUri();
        return ResponseEntity.created(uri).body(criada);
    }

    @PostMapping("/{id}/cancelamento")
    @Operation(summary = "Cancela uma consulta (até 2 horas antes do início)",
            description = "A consulta permanece no histórico com status CANCELADA e guarda quem cancelou. "
                    + "Perfis: ADMIN, RECEPCAO e o próprio PACIENTE.")
    public ConsultaResponse cancelar(@PathVariable Long id, @Valid @RequestBody CancelarConsultaRequest request,
                                     @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.cancelar(id, request, usuario);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Busca uma consulta pelo id",
            description = "Paciente e médico só enxergam as próprias consultas (404 para as demais).")
    public ConsultaResponse buscar(@PathVariable Long id, @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.buscar(id, usuario);
    }

    @GetMapping
    @Operation(summary = "Lista consultas (paginado, com filtros opcionais)",
            description = "PACIENTE vê só as próprias consultas e MEDICO só a própria agenda; "
                    + "filtrar pelo id de outra pessoa responde 403.")
    public PaginaResponse<ConsultaResponse> listar(
            @RequestParam(required = false) Long medicoId,
            @RequestParam(required = false) Long pacienteId,
            @RequestParam(required = false) StatusConsulta status,
            @Parameter(description = "Início a partir de (ISO-8601)", example = "2030-01-01T00:00:00-03:00")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime de,
            @Parameter(description = "Início antes de (ISO-8601)", example = "2030-02-01T00:00:00-03:00")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime ate,
            @PageableDefault(size = 20, sort = "inicio", direction = Sort.Direction.ASC) Pageable pageable,
            @AuthenticationPrincipal UsuarioLogado usuario) {
        return PaginaResponse.de(service.listar(medicoId, pacienteId, status, de, ate, pageable, usuario));
    }
}
