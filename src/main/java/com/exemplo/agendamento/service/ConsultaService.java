package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Consulta;
import com.exemplo.agendamento.domain.OperacaoAuditoria;
import com.exemplo.agendamento.domain.Medico;
import com.exemplo.agendamento.domain.Paciente;
import com.exemplo.agendamento.domain.StatusConsulta;
import com.exemplo.agendamento.dto.AgendarConsultaRequest;
import com.exemplo.agendamento.dto.CancelarConsultaRequest;
import com.exemplo.agendamento.dto.ConsultaResponse;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.ConsultaRepository;
import com.exemplo.agendamento.repository.ConsultaSpecifications;
import com.exemplo.agendamento.repository.MedicoRepository;
import com.exemplo.agendamento.repository.PacienteRepository;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

@Service
public class ConsultaService {

    private final ConsultaRepository consultaRepository;
    private final MedicoRepository medicoRepository;
    private final PacienteRepository pacienteRepository;
    private final AceiteService aceiteService;
    private final VerificadorDeDisponibilidade verificadorDeDisponibilidade;
    private final Clock clock;
    private final ZoneId zonaDeExibicao;
    private final AuditoriaPacienteService auditoria;
    private final NotificacaoOutboxService notificacoes;

    public ConsultaService(ConsultaRepository consultaRepository, MedicoRepository medicoRepository,
                           PacienteRepository pacienteRepository, AceiteService aceiteService,
                           VerificadorDeDisponibilidade verificadorDeDisponibilidade, Clock clock,
                           ZoneId zonaDeExibicao, AuditoriaPacienteService auditoria, NotificacaoOutboxService notificacoes) {
        this.consultaRepository = consultaRepository;
        this.medicoRepository = medicoRepository;
        this.pacienteRepository = pacienteRepository;
        this.aceiteService = aceiteService;
        this.verificadorDeDisponibilidade = verificadorDeDisponibilidade;
        this.clock = clock;
        this.zonaDeExibicao = zonaDeExibicao;
        this.auditoria = auditoria;
        this.notificacoes = notificacoes;
    }

    /**
     * Agenda uma consulta de 30 minutos.
     * <p>
     * Proteção contra concorrência em duas camadas:
     * <ol>
     *   <li>Lock pessimista (SELECT ... FOR UPDATE) no médico e no paciente, sempre nessa ordem
     *       (ordem fixa evita deadlock). Requisições simultâneas para o mesmo médico ou paciente
     *       são serializadas e a segunda enxerga a consulta criada pela primeira.</li>
     *   <li>Exclusion constraints no PostgreSQL (V2): mesmo que algum caminho ignore o lock,
     *       o banco rejeita intervalos sobrepostos; o erro vira HTTP 409.</li>
     * </ol>
     * A espera pelo lock é limitada pelo {@code lock_timeout} da conexão; estourado, a resposta é 409.
     * <p>
     * O paciente precisa ter aceitado a versão em vigor dos documentos legais (422 caso contrário).
     * Recepção e administração agendam para qualquer paciente; o paciente, só para si mesmo (403 caso contrário).
     * <p>
     * Médico com agenda configurada só recebe consultas dentro da disponibilidade (horário de atendimento, fora de
     * intervalos, bloqueios, férias e feriados); fora dela, 422. A verificação roda com o médico travado.
     */
    @Transactional
    public ConsultaResponse agendar(AgendarConsultaRequest request, UsuarioLogado usuario) {
        if (!usuario.podeAlterarConsulta(request.pacienteId())) {
            throw new AccessDeniedException("Agendamento para outro paciente");
        }
        Instant inicio = request.inicio().toInstant();
        Instant fim = inicio.plus(Consulta.DURACAO);

        // rejeição barata, antes de pegar locks; a regra é reaplicada pela entidade depois deles
        if (!inicio.isAfter(agora())) {
            throw new RegraDeNegocioException("Não é permitido agendar consultas no passado");
        }

        Medico medico = medicoRepository.findByIdParaAtualizacao(request.medicoId())
                .orElseThrow(() -> new RecursoNaoEncontradoException("Médico", request.medicoId()));
        Paciente paciente = pacienteRepository.findByIdParaAtualizacao(request.pacienteId())
                .orElseThrow(() -> new RecursoNaoEncontradoException("Paciente", request.pacienteId()));
        aceiteService.exigirAceitesVigentes(paciente.getId());

        // relógio lido depois dos locks: a espera na fila não pode deixar "agora" defasado
        Consulta consulta = Consulta.agendar(paciente, medico, inicio, agora());
        verificadorDeDisponibilidade.exigirDisponivel(medico, inicio, fim);

        if (consultaRepository.existeConflitoDoMedico(medico.getId(), inicio, fim)) {
            throw new ConflitoException("O médico já possui consulta agendada nesse horário");
        }
        if (consultaRepository.existeConflitoDoPaciente(paciente.getId(), inicio, fim)) {
            throw new ConflitoException("O paciente já possui consulta agendada nesse horário");
        }

        GradeDeHorarios.exigir(inicio, zonaDeExibicao);
        consulta = consultaRepository.saveAndFlush(consulta);
        notificacoes.agendada(consulta);
        auditoria.registrar(paciente.getId(), usuario, OperacaoAuditoria.AGENDAMENTO, null);
        return ConsultaResponse.de(consulta, zonaDeExibicao);
    }

    /**
     * Status e prazo de 2 horas são validados pela própria consulta, com o relógio lido depois do lock.
     * Guarda quem cancelou. O médico vê a consulta, mas não cancela (403); consulta de outra pessoa responde 404.
     */
    @Transactional
    public ConsultaResponse cancelar(Long id, CancelarConsultaRequest request, UsuarioLogado usuario) {
        Consulta consulta = consultaRepository.findByIdParaAtualizacao(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Consulta", id));
        exigirPermissaoParaAlterar(consulta, usuario);

        consulta.cancelar(request.motivo().trim(), agora(), usuario.comoResponsavel());
        consultaRepository.flush();
        notificacoes.cancelada(consulta);
        auditoria.registrar(consulta.getPaciente().getId(), usuario, OperacaoAuditoria.CANCELAMENTO_CONSULTA, null);
        return ConsultaResponse.de(consulta, zonaDeExibicao);
    }

    /** O PostgreSQL guarda microssegundos; truncar evita diferença entre a resposta e o que foi persistido. */
    private Instant agora() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static void exigirPermissaoParaAlterar(Consulta consulta, UsuarioLogado usuario) {
        Long medicoId = consulta.getMedico().getId();
        Long pacienteId = consulta.getPaciente().getId();
        if (!usuario.podeAcessarConsulta(medicoId, pacienteId)) {
            throw new RecursoNaoEncontradoException("Consulta", consulta.getId());
        }
        if (!usuario.podeAlterarConsulta(pacienteId)) {
            throw new AccessDeniedException("Alteração de consulta não permitida para o perfil");
        }
    }

    /** Consulta de outro paciente ou de outro médico responde 404, como se não existisse. */
    @Transactional
    public ConsultaResponse buscar(Long id, UsuarioLogado usuario) {
        return consultaRepository.findDetalhadaById(id)
                .filter(c -> usuario.podeAcessarConsulta(c.getMedico().getId(), c.getPaciente().getId()))
                .map(c -> {
                    auditoria.registrar(c.getPaciente().getId(), usuario, OperacaoAuditoria.LEITURA_CONSULTA, null);
                    return ConsultaResponse.de(c, zonaDeExibicao);
                })
                .orElseThrow(() -> new RecursoNaoEncontradoException("Consulta", id));
    }

    /**
     * Paciente lista só as próprias consultas e médico só a própria agenda: o filtro é aplicado à força, e pedir
     * explicitamente o id de outra pessoa responde 403.
     */
    @Transactional
    public Page<ConsultaResponse> listar(Long medicoId, Long pacienteId, StatusConsulta status,
                                         OffsetDateTime de, OffsetDateTime ate, Pageable pageable,
                                         UsuarioLogado usuario) {
        if (usuario.ehPaciente()) {
            pacienteId = restringirAoProprio(pacienteId, usuario.pacienteId());
        } else if (usuario.ehMedico()) {
            medicoId = restringirAoProprio(medicoId, usuario.medicoId());
        }
        if (de != null && ate != null && !ate.isAfter(de)) {
            throw new RegraDeNegocioException("O parâmetro 'ate' deve ser posterior a 'de'");
        }
        var filtro = ConsultaSpecifications.filtrar(medicoId, pacienteId, status,
                de == null ? null : de.toInstant(), ate == null ? null : ate.toInstant());
        return consultaRepository.findAll(filtro, Paginacao.comDesempatePorId(pageable))
                .map(c -> {
                    auditoria.registrar(c.getPaciente().getId(), usuario, OperacaoAuditoria.LEITURA_CONSULTA, null);
                    return ConsultaResponse.de(c, zonaDeExibicao);
                });
    }

    private static Long restringirAoProprio(Long pedido, Long proprio) {
        if (pedido != null && !Objects.equals(pedido, proprio)) {
            throw new AccessDeniedException("Listagem de dados de outra pessoa");
        }
        return proprio;
    }
}
