package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Consulta;
import com.exemplo.agendamento.domain.OperacaoAuditoria;
import com.exemplo.agendamento.domain.Medico;
import com.exemplo.agendamento.dto.ConsultaResponse;
import com.exemplo.agendamento.dto.HistoricoHorarioResponse;
import com.exemplo.agendamento.dto.ReagendarConsultaRequest;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.ConsultaRepository;
import com.exemplo.agendamento.repository.HistoricoHorarioConsultaRepository;
import com.exemplo.agendamento.repository.MedicoRepository;
import com.exemplo.agendamento.repository.PacienteRepository;
import com.exemplo.agendamento.repository.ParticipantesConsulta;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

@Service
public class ReagendamentoService {

    private final ConsultaRepository consultaRepository;
    private final HistoricoHorarioConsultaRepository historicoRepository;
    private final MedicoRepository medicoRepository;
    private final PacienteRepository pacienteRepository;
    private final VerificadorDeDisponibilidade verificadorDeDisponibilidade;
    private final Clock clock;
    private final ZoneId zonaDeExibicao;
    private final AuditoriaPacienteService auditoria;
    private final NotificacaoOutboxService notificacoes;

    public ReagendamentoService(ConsultaRepository consultaRepository,
                                HistoricoHorarioConsultaRepository historicoRepository,
                                MedicoRepository medicoRepository, PacienteRepository pacienteRepository,
                                VerificadorDeDisponibilidade verificadorDeDisponibilidade,
                                Clock clock, ZoneId zonaDeExibicao, AuditoriaPacienteService auditoria,
                                NotificacaoOutboxService notificacoes) {
        this.consultaRepository = consultaRepository;
        this.historicoRepository = historicoRepository;
        this.medicoRepository = medicoRepository;
        this.pacienteRepository = pacienteRepository;
        this.verificadorDeDisponibilidade = verificadorDeDisponibilidade;
        this.clock = clock;
        this.zonaDeExibicao = zonaDeExibicao;
        this.auditoria = auditoria;
        this.notificacoes = notificacoes;
    }

    /**
     * Move a consulta para um novo horário (mesma duração de 30 minutos) e grava o horário anterior no histórico.
     * <p>
     * Concorrência: trava médico, paciente e por último a consulta (SELECT ... FOR UPDATE). A ordem médico → paciente
     * é a mesma do agendamento, então reagendamentos e agendamentos concorrentes do mesmo médico ou paciente são
     * serializados sem deadlock; o lock da consulta serializa com o cancelamento. A consulta só é lida depois dos
     * locks, então as validações usam o estado mais recente. As exclusion constraints (V2) e o {@code @Version}
     * continuam como garantia final.
     * <p>
     * O novo horário precisa estar na disponibilidade do médico, quando ele tem agenda configurada (422 caso
     * contrário). Mudanças posteriores na agenda não afetam a consulta enquanto ela não for reagendada.
     * <p>
     * Guarda quem reagendou. O médico vê a consulta, mas não reagenda (403); consulta de outra pessoa responde 404.
     */
    @Transactional
    public ConsultaResponse reagendar(Long id, ReagendarConsultaRequest request, UsuarioLogado usuario) {
        Instant novoInicio = request.novoInicio().toInstant();
        Instant novoFim = novoInicio.plus(Consulta.DURACAO);

        // rejeição barata, antes de pegar locks; a regra é reaplicada pela entidade depois deles
        if (!novoInicio.isAfter(agora())) {
            throw new RegraDeNegocioException("Não é permitido reagendar para um horário no passado");
        }

        ParticipantesConsulta participantes = consultaRepository.findParticipantesById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Consulta", id));
        // participantes não mudam no reagendamento: a checagem de dono pode ser feita antes dos locks
        exigirPermissaoParaAlterar(id, participantes, usuario);
        Medico medico = medicoRepository.findByIdParaAtualizacao(participantes.medicoId())
                .orElseThrow(() -> new RecursoNaoEncontradoException("Médico", participantes.medicoId()));
        pacienteRepository.findByIdParaAtualizacao(participantes.pacienteId())
                .orElseThrow(() -> new RecursoNaoEncontradoException("Paciente", participantes.pacienteId()));
        Consulta consulta = consultaRepository.findByIdParaAtualizacao(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Consulta", id));

        // relógio lido depois dos locks: prazo de 2 horas e reagendada_em refletem a ordem real de execução
        Instant agora = agora();
        consulta.validarReagendamento(novoInicio, agora);
        verificadorDeDisponibilidade.exigirDisponivel(medico, novoInicio, novoFim);
        if (consultaRepository.existeConflitoDoMedicoIgnorandoConsulta(
                participantes.medicoId(), novoInicio, novoFim, id)) {
            throw new ConflitoException("O médico já possui consulta agendada nesse horário");
        }
        if (consultaRepository.existeConflitoDoPacienteIgnorandoConsulta(
                participantes.pacienteId(), novoInicio, novoFim, id)) {
            throw new ConflitoException("O paciente já possui consulta agendada nesse horário");
        }

        GradeDeHorarios.exigir(novoInicio, zonaDeExibicao);
        historicoRepository.save(consulta.reagendar(novoInicio, normalizar(request.motivo()), agora,
                usuario.comoResponsavel()));
        consultaRepository.flush();
        notificacoes.reagendada(consulta);
        auditoria.registrar(participantes.pacienteId(), usuario, OperacaoAuditoria.REAGENDAMENTO, null);
        return ConsultaResponse.de(consulta, zonaDeExibicao);
    }

    @Transactional
    public List<HistoricoHorarioResponse> historico(Long consultaId, UsuarioLogado usuario) {
        var participantes = consultaRepository.findParticipantesById(consultaId)
                .filter(p -> usuario.podeAcessarConsulta(p.medicoId(), p.pacienteId()))
                .orElseThrow(() -> new RecursoNaoEncontradoException("Consulta", consultaId));
        auditoria.registrar(participantes.pacienteId(), usuario, OperacaoAuditoria.HISTORICO_CONSULTA, null);
        return historicoRepository.findByConsultaIdOrderByReagendadaEmAscIdAsc(consultaId).stream()
                .map(h -> HistoricoHorarioResponse.de(h, zonaDeExibicao))
                .toList();
    }

    private static void exigirPermissaoParaAlterar(Long id, ParticipantesConsulta participantes,
                                                   UsuarioLogado usuario) {
        if (!usuario.podeAcessarConsulta(participantes.medicoId(), participantes.pacienteId())) {
            throw new RecursoNaoEncontradoException("Consulta", id);
        }
        if (!usuario.podeAlterarConsulta(participantes.pacienteId())) {
            throw new AccessDeniedException("Alteração de consulta não permitida para o perfil");
        }
    }

    private static String normalizar(String motivo) {
        return motivo == null || motivo.isBlank() ? null : motivo.trim();
    }

    /** O PostgreSQL guarda microssegundos; truncar evita diferença entre a resposta e o que foi persistido. */
    private Instant agora() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
