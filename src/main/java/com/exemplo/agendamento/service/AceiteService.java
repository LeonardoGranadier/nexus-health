package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.AceiteDocumentoLegal;
import com.exemplo.agendamento.domain.DocumentoLegal;
import com.exemplo.agendamento.domain.Paciente;
import com.exemplo.agendamento.domain.SituacaoDocumentoLegal;
import com.exemplo.agendamento.domain.OperacaoAuditoria;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.dto.AceiteRequest;
import com.exemplo.agendamento.dto.AceiteResponse;
import com.exemplo.agendamento.dto.DocumentoLegalResponse;
import com.exemplo.agendamento.exception.AceitePendenteException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.repository.AceiteDocumentoLegalRepository;
import com.exemplo.agendamento.repository.DocumentoLegalRepository;
import com.exemplo.agendamento.repository.PacienteRepository;
import com.exemplo.agendamento.repository.TravaDeVigenciaDosDocumentos;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class AceiteService {

    /** Resultado do registro: {@code novo} é falso quando o paciente já tinha aceitado a mesma versão. */
    public record Registro(AceiteResponse aceite, boolean novo) {
    }

    private final AceiteDocumentoLegalRepository aceiteRepository;
    private final DocumentoLegalRepository documentoRepository;
    private final PacienteRepository pacienteRepository;
    private final TravaDeVigenciaDosDocumentos trava;
    private final Clock clock;
    private final ZoneId zonaDeExibicao;
    private final AuditoriaPacienteService auditoria;

    public AceiteService(AceiteDocumentoLegalRepository aceiteRepository, DocumentoLegalRepository documentoRepository,
                         PacienteRepository pacienteRepository, TravaDeVigenciaDosDocumentos trava, Clock clock,
                         ZoneId zonaDeExibicao, AuditoriaPacienteService auditoria) {
        this.aceiteRepository = aceiteRepository;
        this.documentoRepository = documentoRepository;
        this.pacienteRepository = pacienteRepository;
        this.trava = trava;
        this.clock = clock;
        this.zonaDeExibicao = zonaDeExibicao;
        this.auditoria = auditoria;
    }

    /**
     * Registra o aceite de uma versão pelo paciente. Idempotente: repetir o aceite da mesma versão devolve o
     * registro original (mesma data), sem criar outro.
     * <p>
     * O lock do paciente serializa aceites simultâneos dele (e os agendamentos dele); o lock compartilhado de
     * vigência impede que a versão seja substituída no meio do registro.
     */
    @Transactional
    public Registro aceitar(Long pacienteId, AceiteRequest request, UsuarioLogado usuario) {
        usuario.exigirAcessoAoPaciente(pacienteId);
        Paciente paciente = pacienteRepository.findByIdParaAtualizacao(pacienteId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Paciente", pacienteId));
        trava.compartilhada();
        DocumentoLegal documento = documentoRepository.findById(request.documentoId())
                .orElseThrow(() -> new RecursoNaoEncontradoException("Documento legal", request.documentoId()));

        var existente = aceiteRepository.findByPacienteIdAndDocumentoId(pacienteId, documento.getId());
        if (existente.isPresent()) {
            auditoria.registrar(pacienteId, usuario, OperacaoAuditoria.HISTORICO_ACEITES, null);
            return new Registro(AceiteResponse.de(existente.get(), pacienteId, zonaDeExibicao), false);
        }

        Instant agora = agora();
        Instant vigenciaAtual = documentoRepository.findVigenciaAtualDoTipo(documento.getTipo(), agora).orElse(null);
        AceiteDocumentoLegal aceite = aceiteRepository.saveAndFlush(
                AceiteDocumentoLegal.registrar(paciente, documento, agora, vigenciaAtual, usuario.comoResponsavel()));
        auditoria.registrar(pacienteId, usuario, OperacaoAuditoria.ACEITE, null);
        return new Registro(AceiteResponse.de(aceite, pacienteId, zonaDeExibicao), true);
    }

    /** Todos os aceites do paciente, inclusive de versões já substituídas, do mais antigo ao mais recente. */
    @Transactional
    public List<AceiteResponse> historico(Long pacienteId, UsuarioLogado usuario) {
        usuario.exigirAcessoAoPaciente(pacienteId);
        garantirQuePacienteExiste(pacienteId);
        auditoria.registrar(pacienteId, usuario, OperacaoAuditoria.HISTORICO_ACEITES, null);
        return aceiteRepository.findHistoricoDoPaciente(pacienteId).stream()
                .map(a -> AceiteResponse.de(a, pacienteId, zonaDeExibicao))
                .toList();
    }

    /** Versões em vigor que o paciente ainda precisa aceitar para poder agendar. */
    @Transactional
    public List<DocumentoLegalResponse> pendencias(Long pacienteId, UsuarioLogado usuario) {
        usuario.exigirAcessoAoPaciente(pacienteId);
        garantirQuePacienteExiste(pacienteId);
        auditoria.registrar(pacienteId, usuario, OperacaoAuditoria.PENDENCIAS_ACEITES, null);
        return documentoRepository.findPendentesDoPacienteEm(pacienteId, agora()).stream()
                .map(d -> DocumentoLegalResponse.de(d, SituacaoDocumentoLegal.VIGENTE, zonaDeExibicao))
                .toList();
    }

    /**
     * Barra o agendamento se o paciente não aceitou a versão em vigor de algum documento legal.
     * Sem nenhuma versão em vigor, não há o que exigir. Roda dentro da transação do agendamento,
     * com o lock compartilhado de vigência mantido até o commit.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void exigirAceitesVigentes(Long pacienteId) {
        trava.compartilhada();
        List<DocumentoLegal> pendentes = documentoRepository.findPendentesDoPacienteEm(pacienteId, agora());
        if (!pendentes.isEmpty()) {
            throw new AceitePendenteException(pendentes);
        }
    }

    private void garantirQuePacienteExiste(Long pacienteId) {
        if (!pacienteRepository.existsById(pacienteId)) {
            throw new RecursoNaoEncontradoException("Paciente", pacienteId);
        }
    }

    private Instant agora() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
