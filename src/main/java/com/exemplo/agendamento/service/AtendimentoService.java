package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Atendimento;
import com.exemplo.agendamento.domain.OperacaoAuditoria;
import com.exemplo.agendamento.domain.Consulta;
import com.exemplo.agendamento.domain.HistoricoStatusAtendimento;
import com.exemplo.agendamento.domain.Responsavel;
import com.exemplo.agendamento.domain.StatusAtendimento;
import com.exemplo.agendamento.dto.AtendimentoResponse;
import com.exemplo.agendamento.dto.CancelarAtendimentoRequest;
import com.exemplo.agendamento.dto.FilaResponse;
import com.exemplo.agendamento.dto.HistoricoStatusAtendimentoResponse;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.AtendimentoRepository;
import com.exemplo.agendamento.repository.ConsultaRepository;
import com.exemplo.agendamento.repository.HistoricoStatusAtendimentoRepository;
import com.exemplo.agendamento.repository.MedicoRepository;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Check-in e fila de atendimento.
 * <p>
 * Concorrência: o check-in trava a consulta (SELECT ... FOR UPDATE), o mesmo lock do cancelamento e do
 * reagendamento, e a constraint {@code uk_atendimentos_consulta} garante um atendimento por consulta. As mudanças
 * de status travam o atendimento, então duas ações sobre o mesmo paciente são serializadas e a segunda vê o status
 * já alterado (422). "Um paciente em atendimento por médico" é checado antes e garantido pelo índice único parcial
 * {@code uk_atendimentos_medico_em_atendimento} (409). O {@code @Version} continua como garantia final.
 * <p>
 * "Chamar o próximo" usa SELECT ... FOR UPDATE e a V9 garante somente um paciente
 * CHAMADO ou EM_ATENDIMENTO por médico, inclusive em dias diferentes.
 * <p>
 * Acesso: check-in pela equipe (ADMIN, RECEPCAO); fila e mudanças de status pela equipe ou pelo médico da fila.
 * Atendimento de outro médico responde 404; fila de outro médico, 403 (como a agenda).
 */
@Service
public class AtendimentoService {

    public static final String CHECKIN_JA_REALIZADO = "Check-in já realizado para essa consulta";
    public static final String MEDICO_EM_ATENDIMENTO = "O médico já está com um paciente em atendimento";
    public static final String MEDICO_OCUPADO = "O médico já está com um paciente chamado ou em atendimento";
    private static final Set<StatusAtendimento> OCUPADOS = Set.of(
            StatusAtendimento.CHAMADO, StatusAtendimento.EM_ATENDIMENTO);
    public static final String FILA_VAZIA = "Nenhum paciente aguardando na fila do médico nesse dia";

    private final AtendimentoRepository atendimentoRepository;
    private final HistoricoStatusAtendimentoRepository historicoRepository;
    private final ConsultaRepository consultaRepository;
    private final MedicoRepository medicoRepository;
    private final Clock clock;
    private final ZoneId zonaDeExibicao;
    private final AuditoriaPacienteService auditoria;
    private final NotificacaoOutboxService notificacoes;

    public AtendimentoService(AtendimentoRepository atendimentoRepository,
                              HistoricoStatusAtendimentoRepository historicoRepository,
                              ConsultaRepository consultaRepository, MedicoRepository medicoRepository,
                              Clock clock, ZoneId zonaDeExibicao, AuditoriaPacienteService auditoria,
                              NotificacaoOutboxService notificacoes) {
        this.atendimentoRepository = atendimentoRepository;
        this.historicoRepository = historicoRepository;
        this.consultaRepository = consultaRepository;
        this.medicoRepository = medicoRepository;
        this.clock = clock;
        this.zonaDeExibicao = zonaDeExibicao;
        this.auditoria = auditoria;
        this.notificacoes = notificacoes;
    }

    @Transactional
    public AtendimentoResponse checkin(Long consultaId, UsuarioLogado usuario) {
        if (!usuario.podeFazerCheckin()) {
            throw new AccessDeniedException("Check-in permitido somente à recepção");
        }
        Consulta consulta = consultaRepository.findByIdParaAtualizacao(consultaId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Consulta", consultaId));
        if (atendimentoRepository.existsByConsultaId(consultaId)) {
            throw new ConflitoException(CHECKIN_JA_REALIZADO);
        }
        Atendimento atendimento = Atendimento.checkin(consulta, agora(), usuario.comoResponsavel());
        atendimentoRepository.save(atendimento);
        historicoRepository.save(atendimento.historicoDoCheckin());
        atendimentoRepository.flush();
        return AtendimentoResponse.de(atendimento, zonaDeExibicao, agora());
    }

    @Transactional
    public AtendimentoResponse chamar(Long id, UsuarioLogado usuario) {
        Atendimento atendimento = travarParaAlterar(id, usuario);
        atendimento.exigirTransicao(StatusAtendimento.CHAMADO);
        exigirMedicoLivre(atendimento.getMedicoId());
        return registrar(atendimento, atendimento.chamar(agora(), usuario.comoResponsavel()));
    }

    /**
     * Chama o primeiro paciente AGUARDANDO da fila do médico no dia (sem data, hoje): o da consulta mais cedo e,
     * no empate, o do check-in mais antigo.
     */
    @Transactional
    public AtendimentoResponse chamarProximo(Long medicoId, LocalDate data, UsuarioLogado usuario) {
        exigirFilaDoMedico(medicoId, usuario);
        exigirMedicoLivre(medicoId);
        LocalDate dia = diaOuHoje(data);
        Atendimento atendimento = atendimentoRepository.findProximoAguardandoParaChamar(
                        medicoId, inicioDoDia(dia), inicioDoDia(dia.plusDays(1)))
                .orElseThrow(() -> new RegraDeNegocioException(FILA_VAZIA));
        return registrar(atendimento, atendimento.chamar(agora(), usuario.comoResponsavel()));
    }

    @Transactional
    public AtendimentoResponse iniciar(Long id, UsuarioLogado usuario) {
        Atendimento atendimento = travarParaAlterar(id, usuario);
        atendimento.exigirTransicao(StatusAtendimento.EM_ATENDIMENTO);
        if (atendimentoRepository.existsByMedicoIdAndStatusAndIdNot(
                atendimento.getMedicoId(), StatusAtendimento.EM_ATENDIMENTO, id)) {
            throw new ConflitoException(MEDICO_EM_ATENDIMENTO);
        }
        return registrar(atendimento, atendimento.iniciar(agora(), usuario.comoResponsavel()));
    }

    @Transactional
    public AtendimentoResponse finalizar(Long id, UsuarioLogado usuario) {
        Atendimento atendimento = travarParaAlterar(id, usuario);
        return registrar(atendimento, atendimento.finalizar(agora(), usuario.comoResponsavel()));
    }

    @Transactional
    public AtendimentoResponse registrarNaoComparecimento(Long id, UsuarioLogado usuario) {
        Atendimento atendimento = travarParaAlterar(id, usuario);
        return registrar(atendimento, atendimento.registrarNaoComparecimento(agora(), usuario.comoResponsavel()));
    }

    @Transactional
    public AtendimentoResponse cancelar(Long id, CancelarAtendimentoRequest request, UsuarioLogado usuario) {
        Atendimento atendimento = travarParaAlterar(id, usuario);
        Responsavel responsavel = usuario.comoResponsavel();
        Instant momento = agora();
        String motivo = request.motivo().trim();
        var historico = atendimento.cancelar(motivo, momento, responsavel);
        atendimento.getConsulta().cancelarPorAtendimento(motivo, momento, responsavel);
        return registrar(atendimento, historico);
    }

    @Transactional
    public AtendimentoResponse buscar(Long id, UsuarioLogado usuario) {
        return atendimentoRepository.findDetalhadoById(id)
                .filter(a -> usuario.podeConduzirFilaDoMedico(a.getMedicoId()))
                .map(a -> {
                    auditoria.registrar(a.getConsulta().getPaciente().getId(), usuario,
                            OperacaoAuditoria.LEITURA_ATENDIMENTO, null);
                    return AtendimentoResponse.de(a, zonaDeExibicao, agora());
                })
                .orElseThrow(() -> new RecursoNaoEncontradoException("Atendimento", id));
    }

    @Transactional
    public List<HistoricoStatusAtendimentoResponse> historico(Long id, UsuarioLogado usuario) {
        Atendimento atendimento = atendimentoRepository.findById(id)
                .filter(a -> usuario.podeConduzirFilaDoMedico(a.getMedicoId()))
                .orElseThrow(() -> new RecursoNaoEncontradoException("Atendimento", id));
        auditoria.registrar(atendimento.getConsulta().getPaciente().getId(), usuario,
                OperacaoAuditoria.HISTORICO_ATENDIMENTO, null);
        return historicoRepository.findByAtendimentoIdOrderByAlteradoEmAscIdAsc(id).stream()
                .map(h -> HistoricoStatusAtendimentoResponse.de(h, zonaDeExibicao))
                .toList();
    }

    /**
     * Fila do médico no dia (fuso {@code app.timezone}; sem data, hoje). Por padrão só os atendimentos ativos
     * (AGUARDANDO, CHAMADO, EM_ATENDIMENTO); com {@code incluirEncerrados}, também os finalizados, cancelados e
     * de quem não compareceu; com {@code incluirAgendados}, também as consultas do dia ainda sem check-in
     * (AGENDADO). Os itens seguem o horário da consulta.
     */
    @Transactional
    public FilaResponse fila(Long medicoId, LocalDate data, boolean incluirEncerrados, boolean incluirAgendados,
                             UsuarioLogado usuario) {
        exigirFilaDoMedico(medicoId, usuario);
        LocalDate dia = diaOuHoje(data);
        Instant de = inicioDoDia(dia);
        Instant ate = inicioDoDia(dia.plusDays(1));
        Set<StatusAtendimento> status = EnumSet.copyOf(StatusAtendimento.ATIVOS);
        if (incluirEncerrados) {
            status.addAll(StatusAtendimento.ENCERRADOS);
        }
        Instant agora = agora();

        List<AtendimentoResponse> doDia = new ArrayList<>();
        atendimentoRepository.findFila(medicoId, de, ate, status)
                .forEach(a -> doDia.add(AtendimentoResponse.de(a, zonaDeExibicao, agora)));
        if (incluirAgendados) {
            atendimentoRepository.findAgendadasSemCheckin(medicoId, de, ate)
                    .forEach(c -> doDia.add(AtendimentoResponse.agendado(c, zonaDeExibicao)));
        }
        doDia.sort(Comparator.comparing((AtendimentoResponse a) -> a.inicioConsulta().toInstant())
                .thenComparing(AtendimentoResponse::checkinEm, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(AtendimentoResponse::consultaId, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(AtendimentoResponse::id, Comparator.nullsLast(Comparator.naturalOrder())));

        List<FilaResponse.Item> itens = new ArrayList<>();
        int aguardando = 0;
        int agendados = 0;
        for (AtendimentoResponse atendimento : doDia) {
            Integer posicao = atendimento.status() == StatusAtendimento.AGUARDANDO ? ++aguardando : null;
            if (atendimento.status() == StatusAtendimento.AGENDADO) {
                agendados++;
            }
            itens.add(new FilaResponse.Item(posicao, atendimento));
        }
        var pendentes = atendimentoRepository.findPendentesAnteriores(medicoId, de, StatusAtendimento.ATIVOS)
                .stream().map(a -> AtendimentoResponse.de(a, zonaDeExibicao, agora)).toList();
        java.util.stream.Stream.concat(doDia.stream(), pendentes.stream())
                .map(a -> a.paciente().id()).distinct()
                .forEach(id -> auditoria.registrar(id, usuario, OperacaoAuditoria.LEITURA_FILA, null));
        return new FilaResponse(medicoId, dia, aguardando, agendados, itens, pendentes);
    }

    private void exigirMedicoLivre(Long medicoId) {
        if (atendimentoRepository.existsByMedicoIdAndStatusIn(medicoId, OCUPADOS)) {
            throw new ConflitoException(MEDICO_OCUPADO);
        }
    }

    private void exigirFilaDoMedico(Long medicoId, UsuarioLogado usuario) {
        if (!usuario.podeConduzirFilaDoMedico(medicoId)) {
            throw new AccessDeniedException("Fila de outro médico");
        }
        if (!medicoRepository.existsById(medicoId)) {
            throw new RecursoNaoEncontradoException("Médico", medicoId);
        }
    }

    private LocalDate diaOuHoje(LocalDate data) {
        return data != null ? data : LocalDate.ofInstant(clock.instant(), zonaDeExibicao);
    }

    private Instant inicioDoDia(LocalDate dia) {
        return dia.atStartOfDay(zonaDeExibicao).toInstant();
    }

    private Atendimento travarParaAlterar(Long id, UsuarioLogado usuario) {
        return atendimentoRepository.findByIdParaAtualizacao(id)
                .filter(a -> usuario.podeConduzirFilaDoMedico(a.getMedicoId()))
                .orElseThrow(() -> new RecursoNaoEncontradoException("Atendimento", id));
    }

    private AtendimentoResponse registrar(Atendimento atendimento, HistoricoStatusAtendimento historico) {
        historicoRepository.save(historico);
        atendimentoRepository.flush();
        switch (atendimento.getStatus()) {
            case CHAMADO -> notificacoes.chamado(atendimento.getConsulta());
            case CANCELADO -> notificacoes.cancelada(atendimento.getConsulta());
            case EM_ATENDIMENTO, FINALIZADO, NAO_COMPARECEU ->
                    notificacoes.encerrarChamada(atendimento.getConsulta().getId());
            default -> { }
        }
        return AtendimentoResponse.de(atendimento, zonaDeExibicao, agora());
    }

    /** O PostgreSQL guarda microssegundos; truncar evita diferença entre a resposta e o que foi persistido. */
    private Instant agora() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
