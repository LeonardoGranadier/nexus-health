package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.dto.DashboardDto.*;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.DashboardService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/dashboard")
@Tag(name="Dashboard",description="Indicadores agregados por período; ate é exclusivo")
public class DashboardController {
    private final DashboardService s;
    public DashboardController(DashboardService s){this.s=s;}
    @GetMapping("/operacional")
    public Operacional operacional(@RequestParam LocalDate de,@RequestParam LocalDate ate,
            @AuthenticationPrincipal UsuarioLogado u){return s.operacional(de,ate,u);}
    @GetMapping("/especialidades")
    public List<Especialidade> especialidades(@RequestParam LocalDate de,@RequestParam LocalDate ate,
            @AuthenticationPrincipal UsuarioLogado u){return s.especialidades(de,ate,u);}
    @GetMapping("/ocupacao")
    public Ocupacao ocupacao(@RequestParam LocalDate de,@RequestParam LocalDate ate,
            @AuthenticationPrincipal UsuarioLogado u){return s.ocupacao(de,ate,u);}
    @GetMapping("/financeiro")
    public Financeiro financeiro(@RequestParam LocalDate de,@RequestParam LocalDate ate,
            @AuthenticationPrincipal UsuarioLogado u){return s.financeiro(de,ate,u);}
    @GetMapping(value="/financeiro.csv",produces="text/csv")
    public ResponseEntity<String> csv(@RequestParam LocalDate de,@RequestParam LocalDate ate,
            @AuthenticationPrincipal UsuarioLogado u){
        return ResponseEntity.ok().contentType(new MediaType("text","csv",java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\"financeiro.csv\"")
                .cacheControl(CacheControl.noStore()).body(s.csv(de,ate,u));
    }
}
