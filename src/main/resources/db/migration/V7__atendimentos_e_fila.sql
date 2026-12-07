-- Check-in e fila de atendimento. A consulta agendada sem check-in está AGENDADO (status derivado, sem linha aqui).
-- O atendimento nasce no check-in (um por consulta) e passa pelos status
-- AGUARDANDO → CHAMADO → EM_ATENDIMENTO → FINALIZADO, com as saídas NAO_COMPARECEU (depois de chamado) e
-- CANCELADO (antes de iniciar). A consulta continua AGENDADA: o atendimento só registra o que aconteceu no dia.

-- Permite a FK composta abaixo: o médico do atendimento é sempre o médico da consulta.
ALTER TABLE consultas ADD CONSTRAINT uk_consultas_id_medico UNIQUE (id, medico_id);

CREATE TABLE atendimentos (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    consulta_id         BIGINT       NOT NULL,
    medico_id           BIGINT       NOT NULL,
    status              VARCHAR(20)  NOT NULL,
    checkin_em          TIMESTAMPTZ  NOT NULL,
    checkin_por_id      BIGINT       NOT NULL REFERENCES usuarios (id),
    checkin_por_papel   VARCHAR(20)  NOT NULL,
    chamado_em          TIMESTAMPTZ,
    iniciado_em         TIMESTAMPTZ,
    encerrado_em        TIMESTAMPTZ,
    motivo_cancelamento VARCHAR(255),
    versao              BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT fk_atendimentos_consulta_medico FOREIGN KEY (consulta_id, medico_id)
        REFERENCES consultas (id, medico_id),
    CONSTRAINT uk_atendimentos_consulta UNIQUE (consulta_id),
    CONSTRAINT ck_atendimentos_status CHECK (
        status IN ('AGUARDANDO', 'CHAMADO', 'EM_ATENDIMENTO', 'FINALIZADO', 'NAO_COMPARECEU', 'CANCELADO')),
    CONSTRAINT ck_atendimentos_checkin_por_papel CHECK (
        checkin_por_papel IN ('ADMIN', 'MEDICO', 'RECEPCAO', 'PACIENTE')),
    -- cada status tem exatamente as marcas de tempo das etapas pelas quais o atendimento passou
    CONSTRAINT ck_atendimentos_etapas CHECK (
        (status = 'AGUARDANDO' AND chamado_em IS NULL AND iniciado_em IS NULL AND encerrado_em IS NULL)
        OR (status = 'CHAMADO' AND chamado_em IS NOT NULL AND iniciado_em IS NULL AND encerrado_em IS NULL)
        OR (status = 'EM_ATENDIMENTO' AND chamado_em IS NOT NULL AND iniciado_em IS NOT NULL
            AND encerrado_em IS NULL)
        OR (status = 'FINALIZADO' AND chamado_em IS NOT NULL AND iniciado_em IS NOT NULL
            AND encerrado_em IS NOT NULL)
        OR (status = 'NAO_COMPARECEU' AND chamado_em IS NOT NULL AND iniciado_em IS NULL
            AND encerrado_em IS NOT NULL)
        OR (status = 'CANCELADO' AND iniciado_em IS NULL AND encerrado_em IS NOT NULL)),
    CONSTRAINT ck_atendimentos_motivo_cancelamento CHECK (
        (status = 'CANCELADO') = (motivo_cancelamento IS NOT NULL))
);

-- O médico atende um paciente por vez (garantia final contra dois "iniciar" concorrentes).
CREATE UNIQUE INDEX uk_atendimentos_medico_em_atendimento ON atendimentos (medico_id)
    WHERE status = 'EM_ATENDIMENTO';
CREATE INDEX idx_atendimentos_medico ON atendimentos (medico_id, checkin_em);

-- Cada mudança de status (o check-in inclusive, como AGENDADO → AGUARDANDO), com quem fez. Só inserção.
CREATE TABLE atendimentos_historico_status (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    atendimento_id     BIGINT       NOT NULL REFERENCES atendimentos (id),
    status_anterior    VARCHAR(20)  NOT NULL,
    status_novo        VARCHAR(20)  NOT NULL,
    motivo             VARCHAR(255),
    alterado_em        TIMESTAMPTZ  NOT NULL,
    alterado_por_id    BIGINT       NOT NULL REFERENCES usuarios (id),
    alterado_por_papel VARCHAR(20)  NOT NULL,
    CONSTRAINT ck_atendimentos_historico_status CHECK (
        status_novo IN ('AGUARDANDO', 'CHAMADO', 'EM_ATENDIMENTO', 'FINALIZADO', 'NAO_COMPARECEU', 'CANCELADO')
        AND status_anterior IN ('AGENDADO', 'AGUARDANDO', 'CHAMADO', 'EM_ATENDIMENTO')
        AND ((status_anterior = 'AGENDADO') = (status_novo = 'AGUARDANDO'))),
    CONSTRAINT ck_atendimentos_historico_papel CHECK (
        alterado_por_papel IN ('ADMIN', 'MEDICO', 'RECEPCAO', 'PACIENTE'))
);
CREATE INDEX idx_atendimentos_historico_atendimento ON atendimentos_historico_status (atendimento_id, alterado_em);

CREATE FUNCTION impedir_alteracao_historico_atendimentos() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'O histórico de status dos atendimentos não pode ser alterado nem excluído';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER tg_atendimentos_historico_somente_insercao
    BEFORE UPDATE OR DELETE ON atendimentos_historico_status
    FOR EACH ROW EXECUTE FUNCTION impedir_alteracao_historico_atendimentos();

CREATE TRIGGER tg_atendimentos_historico_sem_truncate
    BEFORE TRUNCATE ON atendimentos_historico_status
    FOR EACH STATEMENT EXECUTE FUNCTION impedir_alteracao_historico_atendimentos();
