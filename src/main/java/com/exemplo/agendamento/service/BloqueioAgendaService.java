package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.BloqueioAgenda;
import com.exemplo.agendamento.domain.IntervaloOcupado;
import com.exemplo.agendamento.domain.TipoBloqueio;
import com.exemplo.agendamento.dto.BloqueioRequest;
import com.exemplo.agendamento.dto.BloqueioResponse;
import com.exemplo.agendamento.dto.FeriasRequest;
import com.exemplo.agendamento.exception.ConsultasAfetadasException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.BloqueioAgendaRepository;
import com.exemplo.agendamento.repository.ConsultaRepository;
import com.exemplo.agendamento.repository.MedicoRepository;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Bloqueios de agenda e férias do médico. Gerenciados pela equipe (ADMIN, RECEPCAO) ou pelo próprio médico.
 * <p>
 * Consultas existentes são preservadas: bloqueio ou férias que cruzem consulta agendada são recusados (409, com os
 * ids das consultas), para a equipe remarcar ou cancelar antes. Concorrência: o médico é travado
 * (SELECT ... FOR UPDATE) antes da verificação, o mesmo lock que o agendamento pega primeiro; assim uma consulta não
 * entra no período entre a verificação e a gravação do bloqueio.
 */
@Service
public class BloqueioAgendaService {

    private final BloqueioAgendaRepository bloqueioRepository;
    private final MedicoRepository medicoRepository;
    private final ConsultaRepository consultaRepository;
    private final Clock clock;
    private final ZoneId zona;

    public BloqueioAgendaService(BloqueioAgendaRepository bloqueioRepository, MedicoRepository medicoRepository,
                                 ConsultaRepository consultaRepository, Clock clock, ZoneId zonaDeExibicao) {
        this.bloqueioRepository = bloqueioRepository;
        this.medicoRepository = medicoRepository;
        this.consultaRepository = consultaRepository;
        this.clock = clock;
        this.zona = zonaDeExibicao;
    }

    @Transactional
    public BloqueioResponse bloquear(Long medicoId, BloqueioRequest request, UsuarioLogado usuario) {
        return criar(medicoId, TipoBloqueio.BLOQUEIO, request.inicio().toInstant(), request.fim().toInstant(),
                request.motivo(), usuario);
    }

    /** Férias em dias inteiros no fuso da aplicação: do início do primeiro dia ao fim do último (inclusive). */
    @Transactional
    public BloqueioResponse registrarFerias(Long medicoId, FeriasRequest request, UsuarioLogado usuario) {
        DisponibilidadeService.exigirGestaoDaAgenda(medicoId, usuario);
        if (request.dataFim().isBefore(request.dataInicio())) {
            throw new RegraDeNegocioException("O último dia de férias não pode ser anterior ao primeiro");
        }
        Instant inicio = request.dataInicio().atStartOfDay(zona).toInstant();
        Instant fim = request.dataFim().plusDays(1).atStartOfDay(zona).toInstant();
        return criar(medicoId, TipoBloqueio.FERIAS, inicio, fim, request.motivo(), usuario);
    }

    private BloqueioResponse criar(Long medicoId, TipoBloqueio tipo, Instant inicio, Instant fim, String motivo,
                                   UsuarioLogado usuario) {
        DisponibilidadeService.exigirGestaoDaAgenda(medicoId, usuario);
        medicoRepository.findByIdParaAtualizacao(medicoId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Médico", medicoId));

        // relógio lido depois do lock
        Instant agora = agora();
        BloqueioAgenda bloqueio = BloqueioAgenda.criar(medicoId, tipo, inicio, fim, normalizar(motivo),
                usuario.comoResponsavel(), agora);

        // só o trecho que ainda não passou: consultas antigas não impedem bloquear o resto do dia
        Instant inicioEfetivo = inicio.isAfter(agora) ? inicio : agora;
        List<Long> afetadas = consultaRepository.findAgendadasDoMedico(medicoId, inicioEfetivo, fim).stream()
                .map(IntervaloOcupado::consultaId)
                .toList();
        if (!afetadas.isEmpty()) {
            throw new ConsultasAfetadasException("O período cruza consultas já agendadas do médico; "
                    + "remarque ou cancele essas consultas antes de bloquear a agenda", afetadas);
        }
        return BloqueioResponse.de(bloqueioRepository.saveAndFlush(bloqueio), zona);
    }

    /** Bloqueios e férias que cruzam o período informado (datas no fuso da aplicação, inclusive). */
    @Transactional(readOnly = true)
    public List<BloqueioResponse> listar(Long medicoId, LocalDate de, LocalDate ate, UsuarioLogado usuario) {
        DisponibilidadeService.exigirGestaoDaAgenda(medicoId, usuario);
        if (!medicoRepository.existsById(medicoId)) {
            throw new RecursoNaoEncontradoException("Médico", medicoId);
        }
        LocalDate inicio = de != null ? de : LocalDate.ofInstant(agora(), zona);
        LocalDate fim = ate != null ? ate : inicio.plusYears(1);
        if (fim.isBefore(inicio)) {
            throw new RegraDeNegocioException("O parâmetro 'ate' não pode ser anterior a 'de'");
        }
        return bloqueioRepository.findQueCruzam(medicoId, inicio.atStartOfDay(zona).toInstant(),
                        fim.plusDays(1).atStartOfDay(zona).toInstant()).stream()
                .map(b -> BloqueioResponse.de(b, zona))
                .toList();
    }

    /** Remover só libera horários, então não afeta consultas. Trava o médico como as demais alterações de agenda. */
    @Transactional
    public void remover(Long medicoId, Long bloqueioId, UsuarioLogado usuario) {
        DisponibilidadeService.exigirGestaoDaAgenda(medicoId, usuario);
        medicoRepository.findByIdParaAtualizacao(medicoId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Médico", medicoId));
        BloqueioAgenda bloqueio = bloqueioRepository.findByIdAndMedicoId(bloqueioId, medicoId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Bloqueio", bloqueioId));
        bloqueioRepository.delete(bloqueio);
        bloqueioRepository.flush();
    }

    private static String normalizar(String motivo) {
        return motivo == null || motivo.isBlank() ? null : motivo.trim();
    }

    private Instant agora() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
