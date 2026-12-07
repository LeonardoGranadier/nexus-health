package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.*;
import com.exemplo.agendamento.dto.*;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.AtendimentoRepository;
import com.exemplo.agendamento.repository.PacienteRepository;
import com.exemplo.agendamento.repository.RegistroProntuarioRepository;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

@Service
public class ProntuarioService {
    private final RegistroProntuarioRepository registros;
    private final AtendimentoRepository atendimentos;
    private final PacienteRepository pacientes;
    private final AuditoriaPacienteService auditoria;
    private final Clock clock;
    private final ZoneId zona;

    public ProntuarioService(RegistroProntuarioRepository registros, AtendimentoRepository atendimentos,
                             PacienteRepository pacientes, AuditoriaPacienteService auditoria,
                             Clock clock, ZoneId zona) {
        this.registros = registros;
        this.atendimentos = atendimentos;
        this.pacientes = pacientes;
        this.auditoria = auditoria;
        this.clock = clock;
        this.zona = zona;
    }

    @Transactional
    public RegistroProntuarioResponse registrar(Long atendimentoId, EvolucaoProntuarioRequest pedido,
                                                  UsuarioLogado usuario) {
        exigirMedico(usuario);
        Atendimento atendimento = travarAtendimento(atendimentoId, usuario);
        if (registros.existsByAtendimentoIdAndTipo(atendimentoId, TipoRegistroProntuario.EVOLUCAO)) {
            throw new ConflitoException("Já existe evolução clínica neste atendimento; registre um adendo");
        }
        RegistroProntuario registro = RegistroProntuario.evolucao(atendimento, usuario.id(), agora(),
                limpar(pedido.queixaPrincipal()), limpar(pedido.anamnese()), limpar(pedido.alergias()),
                pedido.sinaisVitais() == null ? null : pedido.sinaisVitais().paraDominio(),
                limpar(pedido.hipoteseDiagnostica()), limpar(pedido.evolucao()), limpar(pedido.prescricao()));
        registro = registros.save(registro);
        auditoria.registrar(registro.getPacienteId(), usuario, OperacaoAuditoria.REGISTRO_PRONTUARIO, null);
        return RegistroProntuarioResponse.de(registro, zona);
    }

    @Transactional
    public RegistroProntuarioResponse adendo(Long id, AdendoProntuarioRequest pedido, UsuarioLogado usuario) {
        exigirMedico(usuario);
        RegistroProntuario original = registros.findById(id)
                .filter(r -> Objects.equals(r.getAutorId(), usuario.id())
                        && Objects.equals(r.getMedicoId(), usuario.medicoId()))
                .orElseThrow(() -> new RecursoNaoEncontradoException("Registro de prontuário", id));
        Atendimento atendimento = travarAtendimento(original.getAtendimentoId(), usuario);
        if (atendimento.getStatus() != StatusAtendimento.EM_ATENDIMENTO
                && atendimento.getStatus() != StatusAtendimento.FINALIZADO) {
            throw new RegraDeNegocioException("Adendo não permitido no estado atual do atendimento");
        }
        RegistroProntuario adendo = registros.save(original.adendo(limpar(pedido.texto()), agora()));
        auditoria.registrar(adendo.getPacienteId(), usuario, OperacaoAuditoria.ADENDO_PRONTUARIO, null);
        return RegistroProntuarioResponse.de(adendo, zona);
    }

    /** O médico em atendimento pode ler o histórico; fora dele, apenas seus próprios registros. */
    @Transactional
    public Page<RegistroProntuarioResponse> listar(Long pacienteId, Pageable pageable, UsuarioLogado usuario) {
        Page<RegistroProntuario> pagina;
        Pageable limite = limitar(pageable);
        if (usuario.ehPaciente()) {
            usuario.exigirAcessoAoPaciente(pacienteId);
            exigirPaciente(pacienteId);
            pagina = registros.findByPacienteIdOrderByCriadoEmDescIdDesc(pacienteId, limite);
        } else if (usuario.ehMedico()) {
            if (atendimentos.findVinculoAssistencial(usuario.medicoId(), pacienteId,
                    StatusAtendimento.EM_ATENDIMENTO).isPresent()) {
                pagina = registros.findByPacienteIdOrderByCriadoEmDescIdDesc(pacienteId, limite);
            } else if (registros.existsByPacienteIdAndMedicoId(pacienteId, usuario.medicoId())) {
                pagina = registros.findByPacienteIdAndMedicoIdOrderByCriadoEmDescIdDesc(
                        pacienteId, usuario.medicoId(), limite);
            } else {
                throw new RecursoNaoEncontradoException("Prontuário", pacienteId);
            }
        } else {
            throw new AccessDeniedException("Leitura clínica exige vínculo assistencial ou acesso administrativo");
        }
        auditoria.registrar(pacienteId, usuario, OperacaoAuditoria.LEITURA_PRONTUARIO, null);
        return pagina.map(r -> RegistroProntuarioResponse.de(r, zona));
    }

    @Transactional
    public Page<RegistroProntuarioResponse> acessoAdministrativo(Long pacienteId, MotivoAcesso motivo,
                                                                  Pageable pageable, UsuarioLogado usuario) {
        if (usuario.papel() != Papel.ADMIN) {
            throw new AccessDeniedException("Acesso administrativo restrito");
        }
        if (motivo != MotivoAcesso.AUDITORIA_CLINICA && motivo != MotivoAcesso.GESTAO_INCIDENTE
                && motivo != MotivoAcesso.SOLICITACAO_PACIENTE) {
            throw new RegraDeNegocioException("Motivo inválido para acesso ao prontuário");
        }
        exigirPaciente(pacienteId);
        Page<RegistroProntuario> pagina = registros.findByPacienteIdOrderByCriadoEmDescIdDesc(
                pacienteId, limitar(pageable));
        auditoria.registrar(pacienteId, usuario, OperacaoAuditoria.LEITURA_PRONTUARIO_ADMIN, motivo);
        return pagina.map(r -> RegistroProntuarioResponse.de(r, zona));
    }

    private Atendimento travarAtendimento(Long id, UsuarioLogado usuario) {
        return atendimentos.findByIdParaAtualizacao(id)
                .filter(a -> Objects.equals(a.getMedicoId(), usuario.medicoId()))
                .orElseThrow(() -> new RecursoNaoEncontradoException("Atendimento", id));
    }

    private static void exigirMedico(UsuarioLogado usuario) {
        if (!usuario.ehMedico() || usuario.medicoId() == null) {
            throw new AccessDeniedException("Apenas médico responsável registra dados clínicos");
        }
    }

    private void exigirPaciente(Long pacienteId) {
        if (!pacientes.existsById(pacienteId)) {
            throw new RecursoNaoEncontradoException("Paciente", pacienteId);
        }
    }

    private static Pageable limitar(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), 100));
    }

    private Instant agora() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static String limpar(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim();
    }
}
