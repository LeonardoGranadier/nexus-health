package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.*;
import com.exemplo.agendamento.dto.AuditoriaPacienteResponse;
import com.exemplo.agendamento.repository.AuditoriaPacienteRepository;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AuditoriaPacienteService {
    private final AuditoriaPacienteRepository repository;
    private final Clock clock;
    private final ZoneId zona;

    public AuditoriaPacienteService(AuditoriaPacienteRepository repository, Clock clock, ZoneId zona) {
        this.repository = repository;
        this.clock = clock;
        this.zona = zona;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void registrar(Long pacienteId, UsuarioLogado usuario, OperacaoAuditoria operacao, MotivoAcesso motivo) {
        repository.save(new AuditoriaPaciente(pacienteId, usuario.comoResponsavel(), operacao, motivo, null,
                clock.instant().truncatedTo(ChronoUnit.MICROS)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void registrarAtualizacao(Long pacienteId, UsuarioLogado usuario, Set<CampoPaciente> campos) {
        if (campos.isEmpty()) return;
        String nomes = campos.stream().sorted().map(Enum::name).collect(Collectors.joining(","));
        repository.save(new AuditoriaPaciente(pacienteId, usuario.comoResponsavel(),
                OperacaoAuditoria.ATUALIZACAO_CADASTRAL, null, nomes,
                clock.instant().truncatedTo(ChronoUnit.MICROS)));
    }

    @Transactional(readOnly = true)
    public Page<AuditoriaPacienteResponse> listar(Long pacienteId, Pageable pageable, UsuarioLogado usuario) {
        if (usuario.papel() != Papel.ADMIN) {
            throw new AccessDeniedException("Somente administradores consultam a auditoria");
        }
        var pagina = PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), 100));
        return repository.findByPacienteIdOrderByOcorridoEmDescIdDesc(pacienteId, pagina)
                .map(e -> AuditoriaPacienteResponse.de(e, zona));
    }
}
