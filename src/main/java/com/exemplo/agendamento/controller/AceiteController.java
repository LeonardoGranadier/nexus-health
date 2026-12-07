package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.dto.AceiteRequest;
import com.exemplo.agendamento.dto.AceiteResponse;
import com.exemplo.agendamento.dto.DocumentoLegalResponse;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.service.AceiteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.List;

@RestController
@RequestMapping("/api/pacientes/{pacienteId}/aceites")
@Tag(name = "Aceites de documentos legais", description = "Histórico permanente: aceites não são alterados nem "
        + "excluídos. Perfis: ADMIN, RECEPCAO e o próprio PACIENTE (404 para outros pacientes).")
public class AceiteController {

    private final AceiteService service;

    public AceiteController(AceiteService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Registra o aceite de uma versão de documento legal pelo paciente",
            description = "Aceita a versão em vigor ou uma versão programada. Guarda a versão, o hash SHA-256 do "
                    + "texto aceito, data, autor e modalidade PROPRIO ou ASSISTIDO. "
                    + "Repetir o aceite da mesma versão devolve o registro original.")
    @ApiResponse(responseCode = "201", description = "Aceite registrado")
    @ApiResponse(responseCode = "200", description = "O paciente já tinha aceitado essa versão")
    @ApiResponse(responseCode = "422", description = "Versão ainda em rascunho ou já substituída")
    public ResponseEntity<AceiteResponse> aceitar(@PathVariable Long pacienteId,
                                                  @Valid @RequestBody AceiteRequest request,
                                                  @AuthenticationPrincipal UsuarioLogado usuario) {
        usuario.exigirAcessoAoPaciente(pacienteId);
        AceiteService.Registro registro = service.aceitar(pacienteId, request, usuario);
        if (!registro.novo()) {
            return ResponseEntity.ok(registro.aceite());
        }
        var uri = ServletUriComponentsBuilder.fromCurrentRequest().build().toUri();
        return ResponseEntity.created(uri).body(registro.aceite());
    }

    @GetMapping
    @Operation(summary = "Histórico de aceites do paciente (do mais antigo ao mais recente)")
    public List<AceiteResponse> historico(@PathVariable Long pacienteId,
                                          @AuthenticationPrincipal UsuarioLogado usuario) {
        usuario.exigirAcessoAoPaciente(pacienteId);
        return service.historico(pacienteId, usuario);
    }

    @GetMapping("/pendencias")
    @Operation(summary = "Versões em vigor que o paciente ainda precisa aceitar para agendar")
    public List<DocumentoLegalResponse> pendencias(@PathVariable Long pacienteId,
                                                   @AuthenticationPrincipal UsuarioLogado usuario) {
        usuario.exigirAcessoAoPaciente(pacienteId);
        return service.pendencias(pacienteId, usuario);
    }
}
