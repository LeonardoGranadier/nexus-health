package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Paciente;
import com.exemplo.agendamento.domain.MotivoAcesso;
import com.exemplo.agendamento.domain.OperacaoAuditoria;
import com.exemplo.agendamento.dto.AuditoriaPacienteResponse;
import com.exemplo.agendamento.dto.AtualizarPacienteRequest;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.springframework.security.access.AccessDeniedException;
import com.exemplo.agendamento.dto.PacienteRequest;
import com.exemplo.agendamento.dto.PacienteResponse;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.repository.PacienteRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Locale;

@Service
public class PacienteService {

    private final PacienteRepository repository;
    private final Clock clock;
    private final AuditoriaPacienteService auditoria;

    public PacienteService(PacienteRepository repository, Clock clock, AuditoriaPacienteService auditoria) {
        this.repository = repository;
        this.clock = clock;
        this.auditoria = auditoria;
    }

    @Transactional
    public PacienteResponse cadastrar(PacienteRequest request, UsuarioLogado usuario) {
        exigirEquipe(usuario);
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (repository.existsByCpf(request.cpf())) {
            throw new ConflitoException("Já existe paciente cadastrado com esse CPF");
        }
        if (repository.existsByEmailIgnoreCase(email)) {
            throw new ConflitoException("Já existe paciente cadastrado com esse e-mail");
        }
        Paciente paciente = new Paciente(request.nome().trim(), request.cpf(), email, request.telefone(),
                request.dataNascimento(), clock.instant());
        Paciente salvo = repository.saveAndFlush(paciente);
        auditoria.registrar(salvo.getId(), usuario, OperacaoAuditoria.CADASTRO, null);
        return PacienteResponse.de(salvo).mascarado();
    }

    @Transactional
    public PacienteResponse buscar(Long id, UsuarioLogado usuario) {
        usuario.exigirAcessoAoPaciente(id);
        PacienteResponse resposta = PacienteResponse.de(encontrar(id));
        auditoria.registrar(id, usuario, usuario.ehPaciente() ? OperacaoAuditoria.LEITURA_COMPLETA
                : OperacaoAuditoria.LEITURA, null);
        return usuario.ehPaciente() ? resposta : resposta.mascarado();
    }

    @Transactional
    public PacienteResponse dadosCompletos(Long id, MotivoAcesso motivo, UsuarioLogado usuario) {
        exigirEquipe(usuario);
        java.util.Objects.requireNonNull(motivo, "motivo");
        if (motivo == MotivoAcesso.AUDITORIA_CLINICA || motivo == MotivoAcesso.GESTAO_INCIDENTE) {
            throw new com.exemplo.agendamento.exception.RegraDeNegocioException("Motivo inválido para acesso cadastral");
        }
        PacienteResponse resposta = PacienteResponse.de(encontrar(id));
        auditoria.registrar(id, usuario, OperacaoAuditoria.LEITURA_COMPLETA, motivo);
        return resposta;
    }

    @Transactional
    public PacienteResponse atualizar(Long id, AtualizarPacienteRequest request, UsuarioLogado usuario) {
        exigirEquipe(usuario);
        Paciente paciente = repository.findByIdParaAtualizacao(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Paciente", id));
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (!email.equals(paciente.getEmail()) && repository.existsByEmailIgnoreCase(email)) {
            throw new ConflitoException("Já existe paciente cadastrado com esse e-mail");
        }
        var campos = paciente.atualizar(request.nome().trim(), email, request.telefone(), request.dataNascimento());
        if (!campos.isEmpty()) {
            repository.flush();
            auditoria.registrarAtualizacao(id, usuario, campos);
        } else {
            auditoria.registrar(id, usuario, OperacaoAuditoria.LEITURA, null);
        }
        return PacienteResponse.de(paciente).mascarado();
    }

    @Transactional
    public Page<PacienteResponse> listar(Pageable pageable, UsuarioLogado usuario) {
        exigirEquipe(usuario);
        return repository.findAll(Paginacao.comDesempatePorId(pageable)).map(p -> {
            auditoria.registrar(p.getId(), usuario, OperacaoAuditoria.LISTAGEM, null);
            return PacienteResponse.de(p).mascarado();
        });
    }

    public Page<AuditoriaPacienteResponse> auditoria(Long id, Pageable pageable, UsuarioLogado usuario) {
        return auditoria.listar(id, pageable, usuario);
    }

    private Paciente encontrar(Long id) {
        return repository.findById(id).orElseThrow(() -> new RecursoNaoEncontradoException("Paciente", id));
    }

    private static void exigirEquipe(UsuarioLogado usuario) {
        if (!usuario.ehEquipe()) {
            throw new AccessDeniedException("Operação restrita à equipe");
        }
    }
}
