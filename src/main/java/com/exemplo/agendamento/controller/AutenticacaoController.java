package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.dto.LoginRequest;
import com.exemplo.agendamento.dto.RenovacaoRequest;
import com.exemplo.agendamento.dto.TokensResponse;
import com.exemplo.agendamento.dto.UsuarioResponse;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.AutenticacaoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Autenticação", description = "Login, renovação de tokens e logout")
public class AutenticacaoController {

    private final AutenticacaoService service;

    public AutenticacaoController(AutenticacaoService service) {
        this.service = service;
    }

    @PostMapping("/login")
    @SecurityRequirements
    @Operation(summary = "Autentica com e-mail e senha",
            description = "Devolve o access token (JWT, 15 minutos) e o refresh token (7 dias, uso único). "
                    + "A sessão dura no máximo 30 dias desde o login, mesmo renovando. Depois de várias falhas "
                    + "seguidas para o mesmo e-mail ou IP, o login fica bloqueado por alguns minutos.")
    @ApiResponse(responseCode = "200", description = "Autenticado")
    @ApiResponse(responseCode = "401", description = "E-mail ou senha inválidos, ou usuário desativado")
    @ApiResponse(responseCode = "429", description = "Muitas tentativas falhas; o cabeçalho Retry-After informa "
            + "em quantos segundos tentar de novo")
    public TokensResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest requisicao) {
        return service.login(request, requisicao.getRemoteAddr());
    }

    @PostMapping("/renovacao")
    @SecurityRequirements
    @Operation(summary = "Troca o refresh token por um novo par de tokens",
            description = "O refresh token usado deixa de valer. Reapresentar qualquer refresh token já trocado "
                    + "encerra a sessão inteira (proteção contra token vazado). A renovação não estende a sessão "
                    + "além do prazo máximo contado do login.")
    @ApiResponse(responseCode = "200", description = "Novo par de tokens")
    @ApiResponse(responseCode = "401", description = "Refresh token inválido, expirado ou já utilizado")
    public TokensResponse renovar(@Valid @RequestBody RenovacaoRequest request) {
        return service.renovar(request.refreshToken());
    }

    @PostMapping("/logout")
    @Operation(summary = "Encerra a sessão atual",
            description = "O access token e o refresh token desta sessão param de valer imediatamente.")
    @ApiResponse(responseCode = "204", description = "Sessão encerrada")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal UsuarioLogado usuario) {
        service.logout(usuario);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/eu")
    @Operation(summary = "Dados do usuário autenticado")
    public UsuarioResponse eu(@AuthenticationPrincipal UsuarioLogado usuario) {
        return service.eu(usuario);
    }
}
