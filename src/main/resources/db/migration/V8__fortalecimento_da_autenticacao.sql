-- NH-07A: prazo absoluto das sessões, histórico de refresh tokens já usados e limite de tentativas de login.

-- Prazo absoluto: a renovação estende expira_em, mas nunca além de expira_absoluta_em (contado do login).
-- Sessões já existentes recebem 30 dias desde a criação (o padrão de APP_SESSAO_DURACAO_MAXIMA).
ALTER TABLE sessoes ADD COLUMN expira_absoluta_em TIMESTAMPTZ;
UPDATE sessoes SET expira_absoluta_em = criada_em + INTERVAL '30 days';
UPDATE sessoes SET expira_em = expira_absoluta_em WHERE expira_em > expira_absoluta_em;
ALTER TABLE sessoes ALTER COLUMN expira_absoluta_em SET NOT NULL;
ALTER TABLE sessoes
    ADD CONSTRAINT ck_sessoes_prazo_absoluto CHECK (expira_absoluta_em > criada_em AND expira_em <= expira_absoluta_em);

-- Todos os refresh tokens já trocados de cada sessão (só o hash SHA-256). Reapresentar qualquer um deles,
-- de qualquer geração, indica vazamento e revoga a sessão.
CREATE TABLE sessoes_refresh_tokens_usados (
    refresh_token_hash VARCHAR(64) PRIMARY KEY,
    sessao_id          UUID        NOT NULL REFERENCES sessoes (id) ON DELETE CASCADE,
    usado_em           TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_refresh_tokens_usados_sessao ON sessoes_refresh_tokens_usados (sessao_id);

INSERT INTO sessoes_refresh_tokens_usados (refresh_token_hash, sessao_id, usado_em)
SELECT refresh_token_anterior_hash, id, COALESCE(renovada_em, criada_em)
FROM sessoes
WHERE refresh_token_anterior_hash IS NOT NULL
ON CONFLICT DO NOTHING;

-- Falhas de login por chave (e-mail ou IP, guardados só como SHA-256: o contador não expõe dado pessoal).
-- Ao atingir o limite dentro da janela, a chave fica bloqueada até bloqueado_ate.
CREATE TABLE tentativas_login (
    chave         VARCHAR(80) PRIMARY KEY,
    falhas        INTEGER     NOT NULL,
    janela_inicio TIMESTAMPTZ NOT NULL,
    bloqueado_ate TIMESTAMPTZ,
    CONSTRAINT ck_tentativas_login_falhas CHECK (falhas > 0)
);
