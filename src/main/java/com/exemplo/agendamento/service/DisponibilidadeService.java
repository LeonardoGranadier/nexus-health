package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.AgendaSemanal;
import com.exemplo.agendamento.domain.Consulta;
import com.exemplo.agendamento.domain.Disponibilidade;
import com.exemplo.agendamento.domain.HorarioAtendimento;
import com.exemplo.agendamento.domain.IntervaloAtendimento;
import com.exemplo.agendamento.domain.IntervaloOcupado;
import com.exemplo.agendamento.domain.Medico;
import com.exemplo.agendamento.dto.AgendaSemanalRequest;
import com.exemplo.agendamento.dto.AgendaSemanalResponse;
import com.exemplo.agendamento.dto.HorariosDisponiveisResponse;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.ConsultaRepository;
import com.exemplo.agendamento.repository.HorarioAtendimentoRepository;
import com.exemplo.agendamento.repository.IntervaloAtendimentoRepository;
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
import java.util.List;

/** Agenda semanal do médico (horários e intervalos) e consulta de horários disponíveis. */
@Service
public class DisponibilidadeService {

    /** Maior período aceito na consulta de horários disponíveis. */
    static final int MAXIMO_DE_DIAS = 31;

    private final MedicoRepository medicoRepository;
    private final HorarioAtendimentoRepository horarioRepository;
    private final IntervaloAtendimentoRepository intervaloRepository;
    private final ConsultaRepository consultaRepository;
    private final CarregadorDeDisponibilidade carregador;
    private final Clock clock;
    private final ZoneId zona;

    public DisponibilidadeService(MedicoRepository medicoRepository, HorarioAtendimentoRepository horarioRepository,
                                  IntervaloAtendimentoRepository intervaloRepository,
                                  ConsultaRepository consultaRepository, CarregadorDeDisponibilidade carregador,
                                  Clock clock, ZoneId zonaDeExibicao) {
        this.medicoRepository = medicoRepository;
        this.horarioRepository = horarioRepository;
        this.intervaloRepository = intervaloRepository;
        this.consultaRepository = consultaRepository;
        this.carregador = carregador;
        this.clock = clock;
        this.zona = zonaDeExibicao;
    }

    @Transactional(readOnly = true)
    public AgendaSemanalResponse buscarAgenda(Long medicoId, UsuarioLogado usuario) {
        exigirGestaoDaAgenda(medicoId, usuario);
        Medico medico = medicoRepository.findById(medicoId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Médico", medicoId));
        return resposta(medico, horarioRepository.findByMedicoId(medicoId),
                intervaloRepository.findByMedicoId(medicoId));
    }

    /**
     * Substitui a agenda semanal inteira e liga a regra de disponibilidade para o médico.
     * <p>
     * Concorrência: trava o médico (SELECT ... FOR UPDATE), o mesmo lock que agendamentos e reagendamentos pegam
     * primeiro. Uma consulta nunca é validada contra uma agenda pela metade, e duas definições simultâneas são
     * aplicadas uma depois da outra (vale a última). As exclusion constraints da V6 são a garantia final contra
     * sobreposição.
     * <p>
     * Consultas já agendadas não são alteradas: as que ficarem fora da nova agenda voltam em
     * {@code consultasForaDaDisponibilidade}.
     */
    @Transactional
    public AgendaSemanalResponse definirAgenda(Long medicoId, AgendaSemanalRequest request, UsuarioLogado usuario) {
        exigirGestaoDaAgenda(medicoId, usuario);
        List<HorarioAtendimento> horarios = request.horarios().stream()
                .map(h -> new HorarioAtendimento(medicoId, h.diaSemana(), h.inicio(), h.fim()))
                .toList();
        List<IntervaloAtendimento> intervalos = request.intervalos().stream()
                .map(i -> new IntervaloAtendimento(medicoId, i.diaSemana(), i.inicio(), i.fim(), i.tipo()))
                .toList();
        AgendaSemanal.validar(horarios, intervalos);

        Medico medico = medicoRepository.findByIdParaAtualizacao(medicoId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Médico", medicoId));
        intervaloRepository.removerDoMedico(medicoId);
        horarioRepository.removerDoMedico(medicoId);
        horarioRepository.saveAll(horarios);
        intervaloRepository.saveAll(intervalos);
        medico.configurarAgenda();
        medicoRepository.flush();
        return resposta(medico, horarios, intervalos);
    }

    /**
     * Inícios livres de consulta entre as datas (inclusive, no fuso da aplicação). Aberto a todos os perfis:
     * não revela quem ocupa os horários.
     */
    @Transactional(readOnly = true)
    public HorariosDisponiveisResponse horariosDisponiveis(Long medicoId, LocalDate de, LocalDate ate) {
        if (ate.isBefore(de)) {
            throw new RegraDeNegocioException("O parâmetro 'ate' não pode ser anterior a 'de'");
        }
        if (ChronoUnit.DAYS.between(de, ate) >= MAXIMO_DE_DIAS) {
            throw new RegraDeNegocioException("O período pode ter no máximo " + MAXIMO_DE_DIAS + " dias");
        }
        Medico medico = medicoRepository.findById(medicoId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Médico", medicoId));
        if (!medico.isAgendaConfigurada()) {
            throw new RegraDeNegocioException("O médico ainda não tem agenda de disponibilidade configurada");
        }
        Instant inicio = de.atStartOfDay(zona).toInstant();
        Instant fim = ate.plusDays(1).atStartOfDay(zona).toInstant();
        Disponibilidade disponibilidade = carregador.carregar(medicoId, inicio, fim);
        List<IntervaloOcupado> ocupados = consultaRepository.findAgendadasDoMedico(medicoId, inicio, fim);
        List<HorariosDisponiveisResponse.Horario> horarios = disponibilidade
                .horariosLivres(de, ate, Consulta.DURACAO, ocupados, agora())
                .stream()
                .map(i -> new HorariosDisponiveisResponse.Horario(i.atZone(zona).toOffsetDateTime(),
                        i.plus(Consulta.DURACAO).atZone(zona).toOffsetDateTime()))
                .toList();
        return new HorariosDisponiveisResponse(medicoId, de, ate, zona.getId(), Consulta.DURACAO.toMinutes(),
                horarios);
    }

    private AgendaSemanalResponse resposta(Medico medico, List<HorarioAtendimento> horarios,
                                           List<IntervaloAtendimento> intervalos) {
        return AgendaSemanalResponse.de(medico.getId(), medico.isAgendaConfigurada(), zona.getId(), horarios,
                intervalos, consultasForaDaDisponibilidade(medico));
    }

    /** Consultas futuras ainda agendadas que não cabem mais na disponibilidade (agenda, bloqueios e feriados). */
    private List<Long> consultasForaDaDisponibilidade(Medico medico) {
        if (!medico.isAgendaConfigurada()) {
            return List.of();
        }
        List<IntervaloOcupado> futuras = consultaRepository.findAgendadasFuturasDoMedico(medico.getId(), agora());
        if (futuras.isEmpty()) {
            return List.of();
        }
        Disponibilidade disponibilidade = carregador.carregar(medico.getId(), futuras.getFirst().inicio(),
                futuras.getLast().fim());
        return futuras.stream()
                .filter(c -> disponibilidade.motivoDaIndisponibilidade(c.inicio(), c.fim()).isPresent())
                .map(IntervaloOcupado::consultaId)
                .toList();
    }

    static void exigirGestaoDaAgenda(Long medicoId, UsuarioLogado usuario) {
        if (!usuario.podeGerenciarAgendaDoMedico(medicoId)) {
            throw new AccessDeniedException("Agenda de outro médico");
        }
    }

    private Instant agora() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
