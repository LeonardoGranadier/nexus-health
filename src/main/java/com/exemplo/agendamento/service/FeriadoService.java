package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Feriado;
import com.exemplo.agendamento.dto.FeriadoRequest;
import com.exemplo.agendamento.dto.FeriadoResponse;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.ConsultaRepository;
import com.exemplo.agendamento.repository.FeriadoRepository;
import com.exemplo.agendamento.repository.TravaDosFeriados;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Feriados valem para todos os médicos com agenda configurada, o dia inteiro no fuso da aplicação.
 * <p>
 * Cadastrar não altera consultas existentes: as já agendadas no dia voltam em {@code consultasAfetadas}.
 * Concorrência: o cadastro pega o lock consultivo exclusivo de {@link TravaDosFeriados}; agendamentos pegam o
 * compartilhado. Nenhuma consulta entra no dia sem aparecer na resposta, e cadastros simultâneos da mesma data
 * são serializados (o segundo recebe 409; a constraint {@code uk_feriados_data} é a garantia final).
 */
@Service
public class FeriadoService {

    private final FeriadoRepository feriadoRepository;
    private final ConsultaRepository consultaRepository;
    private final TravaDosFeriados trava;
    private final Clock clock;
    private final ZoneId zona;

    public FeriadoService(FeriadoRepository feriadoRepository, ConsultaRepository consultaRepository,
                          TravaDosFeriados trava, Clock clock, ZoneId zonaDeExibicao) {
        this.feriadoRepository = feriadoRepository;
        this.consultaRepository = consultaRepository;
        this.trava = trava;
        this.clock = clock;
        this.zona = zonaDeExibicao;
    }

    @Transactional
    public FeriadoResponse cadastrar(FeriadoRequest request) {
        if (request.data().isBefore(LocalDate.now(clock.withZone(zona)))) {
            throw new RegraDeNegocioException("Não é permitido cadastrar feriado em data passada");
        }
        trava.exclusiva();
        if (feriadoRepository.existsByData(request.data())) {
            throw new ConflitoException("Já existe feriado cadastrado nessa data");
        }
        Feriado feriado = feriadoRepository.saveAndFlush(
                new Feriado(request.data(), request.descricao().trim(), clock.instant()));
        List<Long> afetadas = consultaRepository.findIdsAgendadasComAgendaConfigurada(
                request.data().atStartOfDay(zona).toInstant(),
                request.data().plusDays(1).atStartOfDay(zona).toInstant());
        return FeriadoResponse.cadastrado(feriado, afetadas);
    }

    @Transactional(readOnly = true)
    public List<FeriadoResponse> listar(LocalDate de, LocalDate ate) {
        LocalDate inicio = de != null ? de : LocalDate.now(clock.withZone(zona));
        LocalDate fim = ate != null ? ate : inicio.plusYears(1);
        if (fim.isBefore(inicio)) {
            throw new RegraDeNegocioException("O parâmetro 'ate' não pode ser anterior a 'de'");
        }
        return feriadoRepository.findByDataBetweenOrderByData(inicio, fim).stream()
                .map(FeriadoResponse::de)
                .toList();
    }

    @Transactional
    public void remover(Long id) {
        Feriado feriado = feriadoRepository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Feriado", id));
        feriadoRepository.delete(feriado);
        feriadoRepository.flush();
    }
}
