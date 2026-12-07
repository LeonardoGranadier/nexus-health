package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.DocumentoLegal;
import com.exemplo.agendamento.domain.TipoDocumentoLegal;
import com.exemplo.agendamento.dto.AtivarDocumentoLegalRequest;
import com.exemplo.agendamento.dto.DocumentoLegalRequest;
import com.exemplo.agendamento.dto.DocumentoLegalResponse;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.DocumentoLegalRepository;
import com.exemplo.agendamento.repository.TravaDeVigenciaDosDocumentos;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class DocumentoLegalService {

    private final DocumentoLegalRepository repository;
    private final TravaDeVigenciaDosDocumentos trava;
    private final Clock clock;
    private final ZoneId zonaDeExibicao;

    public DocumentoLegalService(DocumentoLegalRepository repository, TravaDeVigenciaDosDocumentos trava,
                                 Clock clock, ZoneId zonaDeExibicao) {
        this.repository = repository;
        this.trava = trava;
        this.clock = clock;
        this.zonaDeExibicao = zonaDeExibicao;
    }

    /** Cadastra uma versão como rascunho. O conteúdo é gravado como recebido (é a base do hash). */
    @Transactional
    public DocumentoLegalResponse cadastrar(DocumentoLegalRequest request) {
        String versao = request.versao().trim();
        DocumentoLegal documento = new DocumentoLegal(request.tipo(), versao, request.titulo().trim(),
                request.conteudo(), agora());
        if (repository.existsByTipoAndVersao(request.tipo(), versao)) {
            throw new ConflitoException("Já existe essa versão para esse tipo de documento");
        }
        if (repository.existsByTipoAndHashSha256(request.tipo(), documento.getHashSha256())) {
            throw new ConflitoException("Já existe versão desse tipo de documento com o mesmo conteúdo");
        }
        documento = repository.saveAndFlush(documento);
        return responder(documento, null);
    }

    /**
     * Coloca a versão em vigor agora ou numa data futura. A partir dela, novos agendamentos exigem o aceite
     * dessa versão; consultas já agendadas não são afetadas.
     * <p>
     * Ativações são serializadas pelo lock exclusivo de vigência, que também espera os agendamentos e aceites
     * em andamento terminarem. A unique (tipo, vigente_desde) da V4 é a garantia final.
     */
    @Transactional
    public DocumentoLegalResponse ativar(Long id, AtivarDocumentoLegalRequest request) {
        trava.exclusiva();
        DocumentoLegal documento = repository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Documento legal", id));

        // relógio lido depois do lock: a vigência imediata é posterior a tudo o que já terminou
        Instant agora = agora();
        Instant vigenteDesde = request == null || request.vigenteDesde() == null
                ? agora
                : request.vigenteDesde().toInstant().truncatedTo(ChronoUnit.MICROS);

        if (documento.getVigenteDesde() != null) {
            throw new ConflitoException("A versão " + documento.getVersao() + " já foi ativada");
        }
        if (vigenteDesde.isBefore(agora)) {
            throw new RegraDeNegocioException("A vigência não pode começar no passado");
        }
        repository.findUltimaVigenciaDoTipo(documento.getTipo())
                .filter(ultima -> !vigenteDesde.isAfter(ultima))
                .ifPresent(ultima -> {
                    throw new RegraDeNegocioException("A vigência deve ser posterior à da última versão ativada "
                            + "desse tipo (" + ultima.atZone(zonaDeExibicao).toOffsetDateTime() + ")");
                });

        documento.ativar(vigenteDesde);
        repository.flush();
        return responder(documento, repository.findVigenciaAtualDoTipo(documento.getTipo(), agora).orElse(null),
                agora);
    }

    @Transactional(readOnly = true)
    public DocumentoLegalResponse buscar(Long id) {
        DocumentoLegal documento = repository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Documento legal", id));
        Instant agora = agora();
        return responder(documento, repository.findVigenciaAtualDoTipo(documento.getTipo(), agora).orElse(null),
                agora);
    }

    @Transactional(readOnly = true)
    public Page<DocumentoLegalResponse> listar(TipoDocumentoLegal tipo, Pageable pageable) {
        Instant agora = agora();
        Map<TipoDocumentoLegal, Instant> vigencias = repository.findVigentesEm(agora).stream()
                .collect(Collectors.toMap(DocumentoLegal::getTipo, DocumentoLegal::getVigenteDesde));
        Pageable ordenado = Paginacao.comDesempatePorId(pageable);
        Page<DocumentoLegal> pagina = tipo == null ? repository.findAll(ordenado) : repository.findByTipo(tipo, ordenado);
        return pagina.map(d -> responder(d, vigencias.get(d.getTipo()), agora));
    }

    /** Versão em vigor de cada tipo de documento (tipos sem versão em vigor não aparecem). */
    @Transactional(readOnly = true)
    public List<DocumentoLegalResponse> vigentes() {
        Instant agora = agora();
        return repository.findVigentesEm(agora).stream()
                .map(d -> responder(d, d.getVigenteDesde(), agora))
                .toList();
    }

    private DocumentoLegalResponse responder(DocumentoLegal d, Instant vigenciaAtualDoTipo) {
        return responder(d, vigenciaAtualDoTipo, agora());
    }

    private DocumentoLegalResponse responder(DocumentoLegal d, Instant vigenciaAtualDoTipo, Instant agora) {
        return DocumentoLegalResponse.de(d, d.situacaoEm(agora, vigenciaAtualDoTipo), zonaDeExibicao);
    }

    /** O PostgreSQL guarda microssegundos; truncar evita diferença entre a resposta e o que foi persistido. */
    private Instant agora() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
