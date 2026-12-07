package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.dto.AgendaSemanalRequest;
import com.exemplo.agendamento.dto.AgendaSemanalResponse;
import com.exemplo.agendamento.dto.HorariosDisponiveisResponse;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.DisponibilidadeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/medicos/{id}")
@Tag(name = "Disponibilidade médica")
public class DisponibilidadeController {

    private final DisponibilidadeService service;

    public DisponibilidadeController(DisponibilidadeService service) {
        this.service = service;
    }

    @GetMapping("/agenda-semanal")
    @Operation(summary = "Consulta a agenda semanal do médico (horários de atendimento e intervalos)",
            description = "Perfis: ADMIN, RECEPCAO e o próprio MEDICO. Inclui as consultas futuras agendadas que "
                    + "estão fora da disponibilidade atual.")
    public AgendaSemanalResponse buscar(@PathVariable Long id, @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.buscarAgenda(id, usuario);
    }

    @PutMapping("/agenda-semanal")
    @Operation(summary = "Define a agenda semanal do médico (substitui a anterior)",
            description = "Horas locais no fuso da aplicação, em minuto exato, fim exclusivo. Depois da primeira "
                    + "definição, agendamentos e reagendamentos do médico passam a respeitar a disponibilidade. "
                    + "422 para períodos sobrepostos, intervalo fora do atendimento ou período menor que uma "
                    + "consulta. Consultas já agendadas são mantidas; as que ficarem fora voltam em "
                    + "consultasForaDaDisponibilidade. Perfis: ADMIN, RECEPCAO e o próprio MEDICO.")
    public AgendaSemanalResponse definir(@PathVariable Long id, @Valid @RequestBody AgendaSemanalRequest request,
                                         @AuthenticationPrincipal UsuarioLogado usuario) {
        return service.definirAgenda(id, request, usuario);
    }

    @GetMapping("/horarios-disponiveis")
    @Operation(summary = "Lista os horários livres para consulta do médico",
            description = "Inícios de consulta (30 minutos) em grade a partir do início de cada período de "
                    + "atendimento, sem intervalos, bloqueios, férias, feriados, consultas agendadas e horários "
                    + "passados. Período de até 31 dias. 422 se o médico não tiver agenda configurada. "
                    + "Todos os perfis.")
    public HorariosDisponiveisResponse horariosDisponiveis(
            @PathVariable Long id,
            @Parameter(description = "Primeiro dia (fuso da aplicação)", example = "2030-01-14")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate de,
            @Parameter(description = "Último dia, inclusive", example = "2030-01-18")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate ate) {
        return service.horariosDisponiveis(id, de, ate);
    }
}
