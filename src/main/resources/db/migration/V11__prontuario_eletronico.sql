-- Amplia a classificação dos eventos sem modificar os registros de auditoria anteriores.
ALTER TABLE auditoria_pacientes DROP CONSTRAINT auditoria_pacientes_operacao_check;
ALTER TABLE auditoria_pacientes ADD CONSTRAINT ck_auditoria_operacao CHECK (operacao IN (
    'CADASTRO', 'ATUALIZACAO_CADASTRAL', 'LISTAGEM', 'LEITURA', 'LEITURA_COMPLETA', 'ACEITE',
    'HISTORICO_ACEITES', 'PENDENCIAS_ACEITES', 'AGENDAMENTO', 'CANCELAMENTO_CONSULTA', 'REAGENDAMENTO',
    'LEITURA_CONSULTA', 'HISTORICO_CONSULTA', 'LEITURA_ATENDIMENTO', 'HISTORICO_ATENDIMENTO', 'LEITURA_FILA',
    'LEITURA_PRONTUARIO', 'LEITURA_PRONTUARIO_ADMIN', 'REGISTRO_PRONTUARIO', 'ADENDO_PRONTUARIO'));
ALTER TABLE auditoria_pacientes DROP CONSTRAINT auditoria_pacientes_motivo_check;
ALTER TABLE auditoria_pacientes ADD CONSTRAINT ck_auditoria_motivo_valor CHECK (motivo IN (
    'CONFERENCIA_CADASTRAL', 'SOLICITACAO_PACIENTE', 'CORRECAO_CADASTRAL', 'ATENDIMENTO',
    'AUDITORIA_CLINICA', 'GESTAO_INCIDENTE'));
ALTER TABLE auditoria_pacientes DROP CONSTRAINT ck_auditoria_motivo;
ALTER TABLE auditoria_pacientes ADD CONSTRAINT ck_auditoria_motivo CHECK (
    (operacao = 'LEITURA_COMPLETA' AND papel IN ('ADMIN','RECEPCAO') AND motivo IS NOT NULL
        AND motivo IN ('CONFERENCIA_CADASTRAL', 'SOLICITACAO_PACIENTE', 'CORRECAO_CADASTRAL', 'ATENDIMENTO'))
    OR (operacao = 'LEITURA_COMPLETA' AND papel = 'PACIENTE' AND motivo IS NULL)
    OR (operacao = 'LEITURA_PRONTUARIO_ADMIN' AND papel = 'ADMIN' AND motivo IS NOT NULL
        AND motivo IN ('AUDITORIA_CLINICA', 'GESTAO_INCIDENTE', 'SOLICITACAO_PACIENTE'))
    OR (operacao NOT IN ('LEITURA_COMPLETA','LEITURA_PRONTUARIO_ADMIN') AND motivo IS NULL));
ALTER TABLE auditoria_pacientes ADD CONSTRAINT ck_auditoria_prontuario_papel CHECK (
    (operacao IN ('REGISTRO_PRONTUARIO', 'ADENDO_PRONTUARIO') AND papel = 'MEDICO')
    OR (operacao = 'LEITURA_PRONTUARIO' AND papel IN ('MEDICO', 'PACIENTE'))
    OR operacao NOT IN ('REGISTRO_PRONTUARIO', 'ADENDO_PRONTUARIO', 'LEITURA_PRONTUARIO'));

CREATE TABLE registros_prontuario (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    atendimento_id BIGINT NOT NULL REFERENCES atendimentos(id),
    paciente_id BIGINT NOT NULL REFERENCES pacientes(id),
    medico_id BIGINT NOT NULL REFERENCES medicos(id),
    autor_id BIGINT NOT NULL REFERENCES usuarios(id),
    tipo VARCHAR(20) NOT NULL CHECK (tipo IN ('EVOLUCAO','ADENDO')),
    registro_original_id BIGINT REFERENCES registros_prontuario(id),
    criado_em TIMESTAMPTZ NOT NULL,
    queixa_principal VARCHAR(2000),
    anamnese TEXT,
    alergias TEXT,
    pressao_sistolica INTEGER CHECK (pressao_sistolica BETWEEN 1 AND 999),
    pressao_diastolica INTEGER CHECK (pressao_diastolica BETWEEN 1 AND 999),
    frequencia_cardiaca INTEGER CHECK (frequencia_cardiaca BETWEEN 1 AND 999),
    temperatura NUMERIC(5,2) CHECK (temperatura > 0),
    peso NUMERIC(5,2) CHECK (peso > 0),
    altura NUMERIC(5,2) CHECK (altura > 0),
    hipotese_diagnostica TEXT,
    evolucao TEXT,
    prescricao TEXT,
    texto_adendo TEXT,
    CONSTRAINT ck_prontuario_tipo CHECK (
       (tipo = 'EVOLUCAO' AND registro_original_id IS NULL AND evolucao IS NOT NULL
         AND char_length(btrim(evolucao)) BETWEEN 1 AND 10000 AND texto_adendo IS NULL)
       OR (tipo = 'ADENDO' AND registro_original_id IS NOT NULL AND texto_adendo IS NOT NULL
         AND char_length(btrim(texto_adendo)) BETWEEN 1 AND 10000
         AND queixa_principal IS NULL AND anamnese IS NULL AND alergias IS NULL
         AND pressao_sistolica IS NULL AND pressao_diastolica IS NULL AND frequencia_cardiaca IS NULL
         AND temperatura IS NULL AND peso IS NULL AND altura IS NULL AND hipotese_diagnostica IS NULL
         AND evolucao IS NULL AND prescricao IS NULL)),
    CONSTRAINT ck_prontuario_pressao CHECK ((pressao_sistolica IS NULL) = (pressao_diastolica IS NULL)),
    CONSTRAINT ck_prontuario_textos CHECK (
       char_length(anamnese) <= 10000 AND char_length(alergias) <= 10000
       AND char_length(hipotese_diagnostica) <= 10000 AND char_length(prescricao) <= 10000)
);

CREATE UNIQUE INDEX uk_prontuario_evolucao_atendimento ON registros_prontuario(atendimento_id)
    WHERE tipo = 'EVOLUCAO';
CREATE INDEX idx_prontuario_paciente_data ON registros_prontuario(paciente_id, criado_em DESC, id DESC);
CREATE INDEX idx_prontuario_paciente_medico_data ON registros_prontuario(paciente_id, medico_id, criado_em DESC, id DESC);
CREATE INDEX idx_prontuario_adendos ON registros_prontuario(registro_original_id);

CREATE FUNCTION validar_registro_prontuario() RETURNS trigger AS $$
DECLARE situacao VARCHAR(20);
BEGIN
    SELECT a.status INTO situacao FROM atendimentos a JOIN consultas c ON c.id = a.consulta_id
        WHERE a.id = NEW.atendimento_id AND a.medico_id = NEW.medico_id
          AND c.paciente_id = NEW.paciente_id
        FOR SHARE OF a;
    IF NOT FOUND OR NOT EXISTS (
        SELECT 1 FROM usuarios u WHERE u.id = NEW.autor_id AND u.papel = 'MEDICO'
            AND u.ativo AND u.medico_id = NEW.medico_id
    ) THEN
        RAISE EXCEPTION 'Vínculo clínico ou autoria inválida';
    END IF;
    IF NEW.tipo = 'EVOLUCAO' AND situacao <> 'EM_ATENDIMENTO' THEN
        RAISE EXCEPTION 'Evolução exige atendimento em andamento';
    END IF;
    IF NEW.tipo = 'ADENDO' AND (situacao NOT IN ('EM_ATENDIMENTO','FINALIZADO') OR NOT EXISTS (
        SELECT 1 FROM registros_prontuario r WHERE r.id = NEW.registro_original_id
          AND r.tipo = 'EVOLUCAO' AND r.atendimento_id = NEW.atendimento_id
          AND r.paciente_id = NEW.paciente_id AND r.medico_id = NEW.medico_id AND r.autor_id = NEW.autor_id
    )) THEN
        RAISE EXCEPTION 'Adendo exige evolução original do médico responsável';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER tg_prontuario_validar BEFORE INSERT ON registros_prontuario
    FOR EACH ROW EXECUTE FUNCTION validar_registro_prontuario();

CREATE FUNCTION proteger_registros_prontuario() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Registros de prontuário são somente inserção';
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER tg_prontuario_imutavel BEFORE UPDATE OR DELETE ON registros_prontuario
    FOR EACH ROW EXECUTE FUNCTION proteger_registros_prontuario();
CREATE TRIGGER tg_prontuario_sem_truncate BEFORE TRUNCATE ON registros_prontuario
    FOR EACH STATEMENT EXECUTE FUNCTION proteger_registros_prontuario();
