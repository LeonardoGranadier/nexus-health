package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.dto.ConsultaResponse;
import com.exemplo.agendamento.dto.HistoricoHorarioResponse;
import com.exemplo.agendamento.dto.ReagendarConsultaRequest;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.ReagendamentoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/consultas/{id}")
@Tag(name = "Consultas")
public class ReagendamentoController {

    private final ReagendamentoService service;

    public ReagendamentoController(ReagendamentoService service) {
        this.service = service;
    }

    @PostMapping("/reagendamento")
    @Operation(summary = "Reagenda uma consulta (até 2 horas antes do início)",
            description = "Mantém o id da consulta e grava o horário anterior no histórico. "
                    + "409 se médico ou paciente já tiver consulta no novo horário; "
                    + "422 se a consulta estiver cancelada, fora do prazo, ou o novo horário estiver no passado. "
                    + "Guarda quem reagendou. Perfis: ADMIN, RECEPCAO e o próprio PACIENTE.")
    public ConsultaResponse reagendar(@PathVariable Long id, @Valid @RequestBody ReagendarConsultaRequest request,
                                      @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.reagendar(id, request, usuario);
    }

    @GetMapping("/historico-horarios")
    @Operation(summary = "Lista os horários anteriores da consulta (reagendamentos, do mais antigo ao mais recente)")
    public List<HistoricoHorarioResponse> historico(@PathVariable Long id,
                                                    @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.historico(id, usuario);
    }
}
