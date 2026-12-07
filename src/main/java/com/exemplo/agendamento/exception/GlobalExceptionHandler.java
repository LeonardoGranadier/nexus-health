package com.exemplo.agendamento.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Converte exceções em respostas RFC 9457 (application/problem+json).
 * Erros de MVC (JSON malformado, método não suportado etc.) são tratados pela classe base.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final Map<String, String> MENSAGENS_DE_CONSTRAINT = Map.ofEntries(
            Map.entry("ex_consultas_medico_sem_sobreposicao", "O médico já possui consulta agendada nesse horário"),
            Map.entry("ex_consultas_paciente_sem_sobreposicao", "O paciente já possui consulta agendada nesse horário"),
            Map.entry("uk_pacientes_cpf", "Já existe paciente cadastrado com esse CPF"),
            Map.entry("uk_pacientes_email", "Já existe paciente cadastrado com esse e-mail"),
            Map.entry("uk_medicos_crm", "Já existe médico cadastrado com esse CRM"),
            Map.entry("uk_medicos_email", "Já existe médico cadastrado com esse e-mail"),
            Map.entry("uk_documentos_legais_tipo_versao", "Já existe essa versão para esse tipo de documento"),
            Map.entry("uk_documentos_legais_tipo_hash", "Já existe versão desse tipo de documento com o mesmo conteúdo"),
            Map.entry("uk_documentos_legais_tipo_vigencia", "Já existe versão desse tipo de documento com a mesma vigência"),
            Map.entry("uk_aceites_paciente_documento", "O paciente já aceitou essa versão do documento"),
            Map.entry("uk_usuarios_email", "Já existe usuário cadastrado com esse e-mail"),
            Map.entry("uk_usuarios_paciente", "Esse paciente já possui usuário"),
            Map.entry("uk_usuarios_medico", "Esse médico já possui usuário"),
            Map.entry("uk_feriados_data", "Já existe feriado cadastrado nessa data"),
            Map.entry("ex_horarios_atendimento_sem_sobreposicao", "Os horários de atendimento se sobrepõem"),
            Map.entry("ex_intervalos_atendimento_sem_sobreposicao", "Os intervalos se sobrepõem"),
            Map.entry("uk_atendimentos_consulta", "Check-in já realizado para essa consulta"),
            Map.entry("uk_atendimentos_medico_em_atendimento", "O médico já está com um paciente em atendimento"),
            Map.entry("uk_atendimentos_medico_ocupado", "O médico já está com um paciente chamado ou em atendimento"),
            Map.entry("uk_prontuario_evolucao_atendimento", "Já existe evolução clínica neste atendimento; registre um adendo"),
            Map.entry("uk_procedimento_nome", "Já existe procedimento com esse nome"));

    @ExceptionHandler(RecursoNaoEncontradoException.class)
    public ProblemDetail naoEncontrado(RecursoNaoEncontradoException ex) {
        return problema(HttpStatus.NOT_FOUND, "Recurso não encontrado", ex.getMessage());
    }

    @ExceptionHandler(RegraDeNegocioException.class)
    public ProblemDetail regraDeNegocio(RegraDeNegocioException ex) {
        return problema(HttpStatus.UNPROCESSABLE_CONTENT, "Regra de negócio violada", ex.getMessage());
    }

    @ExceptionHandler(AceitePendenteException.class)
    public ProblemDetail aceitePendente(AceitePendenteException ex) {
        ProblemDetail problema = problema(HttpStatus.UNPROCESSABLE_CONTENT, "Aceite de documentos legais pendente",
                ex.getMessage());
        problema.setProperty("documentosPendentes", ex.getDocumentosPendentes());
        return problema;
    }

    @ExceptionHandler(ConflitoException.class)
    public ProblemDetail conflito(ConflitoException ex) {
        return problema(HttpStatus.CONFLICT, "Conflito", ex.getMessage());
    }

    /** 409 com os ids das consultas agendadas que impedem a operação (ex.: bloqueio sobre consultas). */
    @ExceptionHandler(ConsultasAfetadasException.class)
    public ProblemDetail consultasAfetadas(ConsultasAfetadasException ex) {
        ProblemDetail problema = problema(HttpStatus.CONFLICT, "Conflito", ex.getMessage());
        problema.setProperty("consultas", ex.getConsultas());
        return problema;
    }

    /** Última barreira: constraints do banco (unique / exclusion) violadas por requisições concorrentes. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail integridade(DataIntegrityViolationException ex) {
        String detalhe = String.valueOf(ex.getMostSpecificCause().getMessage()).toLowerCase(Locale.ROOT);
        String mensagem = MENSAGENS_DE_CONSTRAINT.entrySet().stream()
                .filter(e -> detalhe.contains(e.getKey()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse("A operação viola uma restrição de integridade dos dados");
        log.info("Violação de integridade convertida em 409: {}", mensagem);
        return problema(HttpStatus.CONFLICT, "Conflito", mensagem);
    }

    @ExceptionHandler({OptimisticLockingFailureException.class, PessimisticLockingFailureException.class})
    public ProblemDetail concorrencia(RuntimeException ex) {
        return problema(HttpStatus.CONFLICT, "Conflito de concorrência",
                "O registro foi alterado por outra requisição. Tente novamente.");
    }

    /**
     * Pool sem conexão livre dentro do connection-timeout, ou comando que estourou o statement_timeout:
     * situação passageira de carga, não erro do cliente nem bug. A espera por lock (lock_timeout) cai no
     * handler de concorrência acima (409).
     */
    @ExceptionHandler({CannotCreateTransactionException.class, QueryTimeoutException.class})
    public ResponseEntity<ProblemDetail> indisponivel(RuntimeException ex) {
        log.warn("Banco de dados indisponível no momento: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "1")
                .body(problema(HttpStatus.SERVICE_UNAVAILABLE, "Serviço temporariamente indisponível",
                        "O sistema está sobrecarregado. Tente novamente em instantes."));
    }

    /**
     * 401: token ausente, inválido, expirado ou de sessão encerrada (vindo do filtro do Spring Security), ou
     * credenciais recusadas no login/renovação. O motivo detalhado do token não é exposto.
     */
    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> naoAutenticado(AuthenticationException ex) {
        String detalhe = ex instanceof BadCredentialsException
                ? ex.getMessage()
                : "Token de acesso ausente, inválido ou expirado";
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .body(problema(HttpStatus.UNAUTHORIZED, "Não autenticado", detalhe));
    }

    /** 429: login bloqueado temporariamente por excesso de falhas; {@code Retry-After} diz quando tentar de novo. */
    @ExceptionHandler(LoginBloqueadoException.class)
    public ResponseEntity<ProblemDetail> loginBloqueado(LoginBloqueadoException ex) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getSegundosRestantes()))
                .body(problema(HttpStatus.TOO_MANY_REQUESTS, "Muitas tentativas", ex.getMessage()));
    }

    /** 403: autenticado, mas o papel não permite a operação. */
    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail acessoNegado(AccessDeniedException ex) {
        return problema(HttpStatus.FORBIDDEN, "Acesso negado", "Seu perfil não tem permissão para esta operação");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail tipoInvalido(MethodArgumentTypeMismatchException ex) {
        return problema(HttpStatus.BAD_REQUEST, "Parâmetro inválido",
                "Valor inválido para o parâmetro '" + ex.getName() + "'");
    }

    @ExceptionHandler(PropertyReferenceException.class)
    public ProblemDetail ordenacaoInvalida(PropertyReferenceException ex) {
        return problema(HttpStatus.BAD_REQUEST, "Parâmetro inválido",
                "Campo de ordenação inválido: " + ex.getPropertyName());
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail inesperado(Exception ex) {
        log.error("Erro inesperado", ex);
        return problema(HttpStatus.INTERNAL_SERVER_ERROR, "Erro interno", "Ocorreu um erro inesperado");
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        ProblemDetail problema = problema(HttpStatus.BAD_REQUEST, "Dados inválidos",
                "Um ou mais campos estão inválidos");
        List<Map<String, String>> erros = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> Map.of("campo", e.getField(),
                        "mensagem", String.valueOf(e.getDefaultMessage())))
                .toList();
        problema.setProperty("erros", erros);
        return ResponseEntity.badRequest().body(problema);
    }

    private static ProblemDetail problema(HttpStatus status, String titulo, String detalhe) {
        ProblemDetail problema = ProblemDetail.forStatusAndDetail(status, detalhe);
        problema.setTitle(titulo);
        return problema;
    }
}
