-- Documentos legais versionados (termos de uso, política de privacidade) e aceites dos pacientes.
--
-- Uma versão nasce como rascunho (vigente_desde nulo) e entra em vigor quando vigente_desde é definido,
-- uma única vez. A versão vigente de cada tipo é a de maior vigente_desde <= agora: ativar uma versão nova
-- não altera as anteriores, que continuam disponíveis para consulta e como prova dos aceites já dados.
CREATE TABLE documentos_legais (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tipo          VARCHAR(40)  NOT NULL,
    versao        VARCHAR(20)  NOT NULL,
    titulo        VARCHAR(200) NOT NULL,
    conteudo      TEXT         NOT NULL,
    hash_sha256   VARCHAR(64)  NOT NULL,
    criado_em     TIMESTAMPTZ  NOT NULL,
    vigente_desde TIMESTAMPTZ,
    CONSTRAINT ck_documentos_legais_tipo CHECK (tipo IN ('TERMOS_DE_USO', 'POLITICA_DE_PRIVACIDADE')),
    -- o hash gravado é sempre o SHA-256 do conteúdo gravado (UTF-8, hexadecimal minúsculo)
    CONSTRAINT ck_documentos_legais_hash CHECK (hash_sha256 = encode(sha256(convert_to(conteudo, 'UTF8')), 'hex')),
    CONSTRAINT ck_documentos_legais_vigencia CHECK (vigente_desde IS NULL OR vigente_desde >= criado_em),
    CONSTRAINT uk_documentos_legais_tipo_versao UNIQUE (tipo, versao),
    CONSTRAINT uk_documentos_legais_tipo_hash UNIQUE (tipo, hash_sha256),
    -- também serve de índice para achar a versão vigente de cada tipo
    CONSTRAINT uk_documentos_legais_tipo_vigencia UNIQUE (tipo, vigente_desde),
    -- alvo da FK composta dos aceites (o aceite guarda o hash e ele precisa ser o do documento)
    CONSTRAINT uk_documentos_legais_id_hash UNIQUE (id, hash_sha256)
);

-- Conteúdo, versão e hash nunca mudam; a vigência só pode ser definida uma vez; nada é apagado.
CREATE FUNCTION proteger_documentos_legais() RETURNS trigger AS $$
BEGIN
    IF TG_OP <> 'UPDATE' THEN
        RAISE EXCEPTION 'Documentos legais não podem ser excluídos';
    END IF;
    IF NEW.tipo IS DISTINCT FROM OLD.tipo
        OR NEW.versao IS DISTINCT FROM OLD.versao
        OR NEW.titulo IS DISTINCT FROM OLD.titulo
        OR NEW.conteudo IS DISTINCT FROM OLD.conteudo
        OR NEW.hash_sha256 IS DISTINCT FROM OLD.hash_sha256
        OR NEW.criado_em IS DISTINCT FROM OLD.criado_em
        OR (OLD.vigente_desde IS NOT NULL AND NEW.vigente_desde IS DISTINCT FROM OLD.vigente_desde) THEN
        RAISE EXCEPTION 'Documentos legais não podem ser alterados (apenas a vigência, uma única vez)';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER tg_documentos_legais_protegidos
    BEFORE UPDATE OR DELETE ON documentos_legais
    FOR EACH ROW EXECUTE FUNCTION proteger_documentos_legais();

CREATE TRIGGER tg_documentos_legais_sem_truncate
    BEFORE TRUNCATE ON documentos_legais
    FOR EACH STATEMENT EXECUTE FUNCTION proteger_documentos_legais();

-- Aceites: só inserção. Guardam a versão aceita (documento_id), o hash do texto aceito e o momento do aceite.
CREATE TABLE aceites_documentos_legais (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    paciente_id  BIGINT      NOT NULL REFERENCES pacientes (id),
    documento_id BIGINT      NOT NULL,
    hash_sha256  VARCHAR(64) NOT NULL,
    aceito_em    TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_aceites_documento FOREIGN KEY (documento_id, hash_sha256)
        REFERENCES documentos_legais (id, hash_sha256),
    CONSTRAINT uk_aceites_paciente_documento UNIQUE (paciente_id, documento_id)
);

CREATE INDEX idx_aceites_documento ON aceites_documentos_legais (documento_id);

CREATE FUNCTION impedir_alteracao_aceites() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Aceites de documentos legais não podem ser alterados nem excluídos';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER tg_aceites_somente_insercao
    BEFORE UPDATE OR DELETE ON aceites_documentos_legais
    FOR EACH ROW EXECUTE FUNCTION impedir_alteracao_aceites();

CREATE TRIGGER tg_aceites_sem_truncate
    BEFORE TRUNCATE ON aceites_documentos_legais
    FOR EACH STATEMENT EXECUTE FUNCTION impedir_alteracao_aceites();
