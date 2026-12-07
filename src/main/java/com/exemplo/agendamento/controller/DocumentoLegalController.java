package com.exemplo.agendamento.controller;

import com.exemplo.agendamento.domain.TipoDocumentoLegal;
import com.exemplo.agendamento.dto.AtivarDocumentoLegalRequest;
import com.exemplo.agendamento.dto.DocumentoLegalRequest;
import com.exemplo.agendamento.dto.DocumentoLegalResponse;
import com.exemplo.agendamento.dto.PaginaResponse;
import com.exemplo.agendamento.service.DocumentoLegalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.List;

@RestController
@RequestMapping("/api/documentos-legais")
@Tag(name = "Documentos legais", description = "Versões dos termos de uso e da política de privacidade. "
        + "Cadastro, ativação e listagem completa: ADMIN. Versões em vigor: público.")
public class DocumentoLegalController {

    private final DocumentoLegalService service;

    public DocumentoLegalController(DocumentoLegalService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Cadastra uma versão de documento legal (como rascunho)",
            description = "Calcula o SHA-256 do conteúdo (UTF-8). Versão ou conteúdo repetidos no mesmo tipo: 409. "
                    + "Depois de cadastrado, o documento não pode ser alterado nem excluído.")
    public ResponseEntity<DocumentoLegalResponse> cadastrar(@Valid @RequestBody DocumentoLegalRequest request) {
        DocumentoLegalResponse criado = service.cadastrar(request);
        var uri = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(criado.id()).toUri();
        return ResponseEntity.created(uri).body(criado);
    }

    @PostMapping("/{id}/ativacao")
    @Operation(summary = "Coloca a versão em vigor",
            description = "Sem corpo (ou sem vigenteDesde), vale a partir de agora; com vigenteDesde, a partir da "
                    + "data informada (não pode ser passada e deve ser posterior à da última versão ativada do tipo). "
                    + "A partir da vigência, novos agendamentos exigem o aceite dessa versão; consultas já agendadas "
                    + "são preservadas. Uma versão só pode ser ativada uma vez (409).")
    public DocumentoLegalResponse ativar(@PathVariable Long id,
                                         @Valid @RequestBody(required = false) AtivarDocumentoLegalRequest request) {
        return service.ativar(id, request);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Busca uma versão de documento legal pelo id")
    public DocumentoLegalResponse buscar(@PathVariable Long id) {
        return service.buscar(id);
    }

    @GetMapping
    @Operation(summary = "Lista as versões de documentos legais (paginado)")
    public PaginaResponse<DocumentoLegalResponse> listar(
            @Parameter(description = "Filtra por tipo de documento") @RequestParam(required = false)
            TipoDocumentoLegal tipo,
            @PageableDefault(size = 20, sort = "criadoEm", direction = Sort.Direction.DESC) Pageable pageable) {
        return PaginaResponse.de(service.listar(tipo, pageable));
    }

    @GetMapping("/vigentes")
    @Operation(summary = "Versões em vigor agora (uma por tipo)", description = "Público: não exige login.")
    @SecurityRequirements
    public List<DocumentoLegalResponse> vigentes() {
        return service.vigentes();
    }
}
