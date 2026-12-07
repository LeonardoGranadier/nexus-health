-- A autoria dos aceites anteriores é desconhecida; não reescrevemos o histórico.
ALTER TABLE aceites_documentos_legais
    ADD COLUMN registrado_por_id BIGINT REFERENCES usuarios(id),
    ADD COLUMN registrado_por_papel VARCHAR(20),
    ADD COLUMN modalidade VARCHAR(20);

ALTER TABLE aceites_documentos_legais ADD CONSTRAINT ck_aceites_autoria CHECK (
    (registrado_por_id IS NULL AND registrado_por_papel IS NULL AND modalidade IS NULL)
    OR (registrado_por_id IS NOT NULL AND registrado_por_papel IS NOT NULL AND modalidade IS NOT NULL AND
        ((modalidade = 'PROPRIO' AND registrado_por_papel = 'PACIENTE')
          OR (modalidade = 'ASSISTIDO' AND registrado_por_papel IN ('ADMIN', 'RECEPCAO'))))
);

CREATE FUNCTION exigir_autoria_aceite() RETURNS trigger AS $$
BEGIN
    IF NEW.registrado_por_id IS NULL OR NOT EXISTS (
        SELECT 1 FROM usuarios u WHERE u.id = NEW.registrado_por_id
          AND u.papel = NEW.registrado_por_papel AND u.ativo
          AND (u.papel IN ('ADMIN', 'RECEPCAO') OR
               (u.papel = 'PACIENTE' AND u.paciente_id = NEW.paciente_id))
    ) THEN
        RAISE EXCEPTION 'Novo aceite exige autoria válida';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER tg_aceite_exige_autoria BEFORE INSERT ON aceites_documentos_legais
    FOR EACH ROW EXECUTE FUNCTION exigir_autoria_aceite();

CREATE TABLE auditoria_pacientes (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    paciente_id BIGINT NOT NULL REFERENCES pacientes(id),
    usuario_id BIGINT NOT NULL REFERENCES usuarios(id),
    papel VARCHAR(20) NOT NULL CHECK (papel IN ('ADMIN', 'RECEPCAO', 'PACIENTE', 'MEDICO')),
    operacao VARCHAR(40) NOT NULL CHECK (operacao IN ('CADASTRO', 'ATUALIZACAO_CADASTRAL', 'LISTAGEM', 'LEITURA',
        'LEITURA_COMPLETA', 'ACEITE', 'HISTORICO_ACEITES', 'PENDENCIAS_ACEITES',
        'AGENDAMENTO', 'CANCELAMENTO_CONSULTA', 'REAGENDAMENTO', 'LEITURA_CONSULTA', 'HISTORICO_CONSULTA',
        'LEITURA_ATENDIMENTO', 'HISTORICO_ATENDIMENTO', 'LEITURA_FILA')),
    motivo VARCHAR(40) CHECK (motivo IN ('CONFERENCIA_CADASTRAL', 'SOLICITACAO_PACIENTE',
        'CORRECAO_CADASTRAL', 'ATENDIMENTO')),
    campos_alterados VARCHAR(100),
    CONSTRAINT ck_auditoria_campos CHECK (
        (operacao = 'ATUALIZACAO_CADASTRAL' AND campos_alterados IS NOT NULL AND
          campos_alterados ~ '^(NOME|EMAIL|TELEFONE|DATA_NASCIMENTO)(,(NOME|EMAIL|TELEFONE|DATA_NASCIMENTO))*$')
        OR (operacao <> 'ATUALIZACAO_CADASTRAL' AND campos_alterados IS NULL)),
    ocorrido_em TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_auditoria_motivo CHECK (
        (operacao = 'LEITURA_COMPLETA' AND papel IN ('ADMIN','RECEPCAO') AND motivo IS NOT NULL)
        OR (operacao <> 'LEITURA_COMPLETA' AND motivo IS NULL)
        OR (operacao = 'LEITURA_COMPLETA' AND papel = 'PACIENTE' AND motivo IS NULL))
);

CREATE INDEX idx_auditoria_paciente_data ON auditoria_pacientes (paciente_id, ocorrido_em DESC, id DESC);
CREATE INDEX idx_auditoria_usuario_data ON auditoria_pacientes (usuario_id, ocorrido_em DESC, id DESC);

CREATE FUNCTION proteger_auditoria_pacientes() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Auditoria de pacientes é somente inserção';
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER tg_auditoria_pacientes_imutavel BEFORE UPDATE OR DELETE ON auditoria_pacientes
    FOR EACH ROW EXECUTE FUNCTION proteger_auditoria_pacientes();
CREATE TRIGGER tg_auditoria_pacientes_sem_truncate BEFORE TRUNCATE ON auditoria_pacientes
    FOR EACH STATEMENT EXECUTE FUNCTION proteger_auditoria_pacientes();
