package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.Usuario;
import com.exemplo.agendamento.dto.UsuarioRequest;
import com.exemplo.agendamento.dto.UsuarioResponse;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.MedicoRepository;
import com.exemplo.agendamento.repository.PacienteRepository;
import com.exemplo.agendamento.repository.SessaoRepository;
import com.exemplo.agendamento.repository.UsuarioRepository;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Objects;

/** Gestão de usuários (somente ADMIN). Usuários não são excluídos: são desativados, preservando a auditoria. */
@Service
public class UsuarioService {

    private final UsuarioRepository usuarioRepository;
    private final SessaoRepository sessaoRepository;
    private final PacienteRepository pacienteRepository;
    private final MedicoRepository medicoRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final ZoneId zonaDeExibicao;

    public UsuarioService(UsuarioRepository usuarioRepository, SessaoRepository sessaoRepository,
                          PacienteRepository pacienteRepository, MedicoRepository medicoRepository,
                          PasswordEncoder passwordEncoder, Clock clock, ZoneId zonaDeExibicao) {
        this.usuarioRepository = usuarioRepository;
        this.sessaoRepository = sessaoRepository;
        this.pacienteRepository = pacienteRepository;
        this.medicoRepository = medicoRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.zonaDeExibicao = zonaDeExibicao;
    }

    @Transactional
    public UsuarioResponse criar(UsuarioRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        validarVinculo(request);
        if (usuarioRepository.existsByEmail(email)) {
            throw new ConflitoException("Já existe usuário cadastrado com esse e-mail");
        }
        if (request.pacienteId() != null && usuarioRepository.existsByPacienteId(request.pacienteId())) {
            throw new ConflitoException("Esse paciente já possui usuário");
        }
        if (request.medicoId() != null && usuarioRepository.existsByMedicoId(request.medicoId())) {
            throw new ConflitoException("Esse médico já possui usuário");
        }
        Usuario usuario = new Usuario(email, passwordEncoder.encode(request.senha()), request.papel(),
                request.pacienteId(), request.medicoId(), agora());
        return UsuarioResponse.de(usuarioRepository.saveAndFlush(usuario), zonaDeExibicao);
    }

    @Transactional(readOnly = true)
    public UsuarioResponse buscar(Long id) {
        return UsuarioResponse.de(carregar(id), zonaDeExibicao);
    }

    /** Listagem com e-mail mascarado; o detalhe (GET por id) traz o e-mail completo. */
    @Transactional(readOnly = true)
    public Page<UsuarioResponse> listar(Pageable pageable) {
        return usuarioRepository.findAll(Paginacao.comDesempatePorId(pageable))
                .map(u -> UsuarioResponse.de(u, zonaDeExibicao).mascarado());
    }

    /** Desativa o usuário e encerra todas as sessões dele na hora. */
    @Transactional
    public UsuarioResponse desativar(Long id, UsuarioLogado responsavel) {
        if (Objects.equals(id, responsavel.id())) {
            throw new RegraDeNegocioException("Não é permitido desativar o próprio usuário");
        }
        Usuario usuario = carregar(id);
        usuario.desativar();
        sessaoRepository.revogarTodasDoUsuario(id, agora());
        return UsuarioResponse.de(usuario, zonaDeExibicao);
    }

    @Transactional
    public UsuarioResponse reativar(Long id) {
        Usuario usuario = carregar(id);
        usuario.reativar();
        return UsuarioResponse.de(usuario, zonaDeExibicao);
    }

    private void validarVinculo(UsuarioRequest request) {
        Papel papel = request.papel();
        boolean exigePaciente = papel == Papel.PACIENTE;
        boolean exigeMedico = papel == Papel.MEDICO;
        if (exigePaciente != (request.pacienteId() != null) || exigeMedico != (request.medicoId() != null)) {
            throw new RegraDeNegocioException(
                    "Usuário PACIENTE exige pacienteId, MEDICO exige medicoId; ADMIN e RECEPCAO não têm vínculo");
        }
        if (exigePaciente && !pacienteRepository.existsById(request.pacienteId())) {
            throw new RecursoNaoEncontradoException("Paciente", request.pacienteId());
        }
        if (exigeMedico && !medicoRepository.existsById(request.medicoId())) {
            throw new RecursoNaoEncontradoException("Médico", request.medicoId());
        }
    }

    private Usuario carregar(Long id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Usuário", id));
    }

    private Instant agora() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
