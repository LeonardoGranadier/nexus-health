package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.Medico;
import com.exemplo.agendamento.dto.MedicoRequest;
import com.exemplo.agendamento.dto.MedicoResponse;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.repository.MedicoRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Locale;

@Service
public class MedicoService {

    private final MedicoRepository repository;
    private final Clock clock;

    public MedicoService(MedicoRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional
    public MedicoResponse cadastrar(MedicoRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String crm = request.crm().trim().toUpperCase(Locale.ROOT);
        if (repository.existsByCrmIgnoreCase(crm)) {
            throw new ConflitoException("Já existe médico cadastrado com esse CRM");
        }
        if (repository.existsByEmailIgnoreCase(email)) {
            throw new ConflitoException("Já existe médico cadastrado com esse e-mail");
        }
        Medico medico = new Medico(request.nome().trim(), crm, request.especialidade(), email, clock.instant());
        return MedicoResponse.de(repository.saveAndFlush(medico));
    }

    @Transactional(readOnly = true)
    public MedicoResponse buscar(Long id) {
        return repository.findById(id)
                .map(MedicoResponse::de)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Médico", id));
    }

    /** Listagem com e-mail mascarado. */
    @Transactional(readOnly = true)
    public Page<MedicoResponse> listar(Pageable pageable) {
        return repository.findAll(Paginacao.comDesempatePorId(pageable)).map(m -> MedicoResponse.de(m).mascarado());
    }
}
