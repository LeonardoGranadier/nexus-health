-- Usuários da API, sessões de autenticação (refresh token) e responsável por cancelamentos e reagendamentos.

CREATE TABLE usuarios (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    email       VARCHAR(120) NOT NULL,
    senha_hash  VARCHAR(100) NOT NULL,
    papel       VARCHAR(20)  NOT NULL,
    paciente_id BIGINT REFERENCES pacientes (id),
    medico_id   BIGINT REFERENCES medicos (id),
    ativo       BOOLEAN      NOT NULL DEFAULT TRUE,
    criado_em   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_usuarios_papel CHECK (papel IN ('ADMIN', 'MEDICO', 'RECEPCAO', 'PACIENTE')),
    -- paciente e médico ficam presos ao próprio cadastro; os demais papéis não têm vínculo
    CONSTRAINT ck_usuarios_vinculo CHECK (
        (papel = 'PACIENTE' AND paciente_id IS NOT NULL AND medico_id IS NULL)
        OR (papel = 'MEDICO' AND medico_id IS NOT NULL AND paciente_id IS NULL)
        OR (papel IN ('ADMIN', 'RECEPCAO') AND paciente_id IS NULL AND medico_id IS NULL)),
    CONSTRAINT ck_usuarios_email_minusculo CHECK (email = lower(email)),
    -- só hash BCrypt ($2a$/$2b$/$2y$): senha em texto puro não entra nem por SQL direto
    CONSTRAINT ck_usuarios_senha_bcrypt CHECK (senha_hash ~ '^\$2[aby]\$[0-9]{2}\$.{53}$'),
    CONSTRAINT uk_usuarios_email UNIQUE (email),
    CONSTRAINT uk_usuarios_paciente UNIQUE (paciente_id),
    CONSTRAINT uk_usuarios_medico UNIQUE (medico_id)
);

-- Uma sessão por login. O refresh token é guardado só como SHA-256 e trocado a cada renovação;
-- o hash anterior fica guardado para detectar reuso (token vazado) e revogar a sessão.
CREATE TABLE sessoes (
    id                          UUID PRIMARY KEY,
    usuario_id                  BIGINT      NOT NULL REFERENCES usuarios (id),
    refresh_token_hash          VARCHAR(64) NOT NULL,
    refresh_token_anterior_hash VARCHAR(64),
    criada_em                   TIMESTAMPTZ NOT NULL,
    renovada_em                 TIMESTAMPTZ,
    expira_em                   TIMESTAMPTZ NOT NULL,
    revogada_em                 TIMESTAMPTZ,
    CONSTRAINT uk_sessoes_refresh_token UNIQUE (refresh_token_hash),
    CONSTRAINT ck_sessoes_expiracao CHECK (expira_em > criada_em)
);
CREATE INDEX idx_sessoes_refresh_token_anterior ON sessoes (refresh_token_anterior_hash);
CREATE INDEX idx_sessoes_usuario_ativas ON sessoes (usuario_id) WHERE revogada_em IS NULL;

-- Responsável pelo cancelamento: id do usuário e o papel que ele tinha no momento.
-- Cancelamentos anteriores a esta migration ficam sem responsável (NULL).
ALTER TABLE consultas
    ADD COLUMN cancelada_por_id    BIGINT REFERENCES usuarios (id),
    ADD COLUMN cancelada_por_papel VARCHAR(20);
ALTER TABLE consultas
    ADD CONSTRAINT ck_consultas_responsavel_cancelamento CHECK (
        (cancelada_por_id IS NULL AND cancelada_por_papel IS NULL)
        OR (status = 'CANCELADA' AND cancelada_por_id IS NOT NULL
            AND cancelada_por_papel IN ('ADMIN', 'MEDICO', 'RECEPCAO', 'PACIENTE')));

-- Responsável pelo reagendamento (o histórico continua somente inserção: trigger da V3).
ALTER TABLE consultas_historico_horarios
    ADD COLUMN reagendada_por_id    BIGINT REFERENCES usuarios (id),
    ADD COLUMN reagendada_por_papel VARCHAR(20);
ALTER TABLE consultas_historico_horarios
    ADD CONSTRAINT ck_historico_horarios_responsavel CHECK (
        (reagendada_por_id IS NULL AND reagendada_por_papel IS NULL)
        OR (reagendada_por_id IS NOT NULL
            AND reagendada_por_papel IN ('ADMIN', 'MEDICO', 'RECEPCAO', 'PACIENTE')));
