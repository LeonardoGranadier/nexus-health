CREATE TABLE procedimentos_financeiros (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome VARCHAR(120) NOT NULL,
    preco NUMERIC(12,2) NOT NULL CHECK (preco > 0),
    criado_por BIGINT NOT NULL REFERENCES usuarios(id),
    criado_em TIMESTAMPTZ NOT NULL
);
CREATE UNIQUE INDEX uk_procedimento_nome ON procedimentos_financeiros(lower(nome));

CREATE TABLE cobrancas (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    consulta_id BIGINT NOT NULL UNIQUE REFERENCES consultas(id),
    procedimento_id BIGINT NOT NULL REFERENCES procedimentos_financeiros(id),
    valor NUMERIC(12,2) NOT NULL CHECK (valor > 0),
    criado_por BIGINT NOT NULL REFERENCES usuarios(id),
    criado_em TIMESTAMPTZ NOT NULL
);

CREATE TABLE caixas_financeiros (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    saldo_inicial NUMERIC(12,2) NOT NULL CHECK (saldo_inicial >= 0),
    aberto_por BIGINT NOT NULL REFERENCES usuarios(id),
    aberto_em TIMESTAMPTZ NOT NULL,
    fechado_por BIGINT REFERENCES usuarios(id),
    fechado_em TIMESTAMPTZ,
    saldo_final NUMERIC(14,2),
    CONSTRAINT ck_caixa_fechamento CHECK (
        (fechado_por IS NULL AND fechado_em IS NULL AND saldo_final IS NULL)
        OR (fechado_por IS NOT NULL AND fechado_em IS NOT NULL AND saldo_final IS NOT NULL))
);
CREATE UNIQUE INDEX uk_caixa_aberto ON caixas_financeiros ((true)) WHERE fechado_em IS NULL;

CREATE TABLE movimentos_financeiros (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    cobranca_id BIGINT REFERENCES cobrancas(id),
    caixa_id BIGINT REFERENCES caixas_financeiros(id),
    tipo VARCHAR(20) NOT NULL CHECK (tipo IN ('PAGAMENTO','ESTORNO','DESCONTO','DESPESA')),
    metodo VARCHAR(20) CHECK (metodo IN ('PIX','CARTAO','DINHEIRO')),
    valor NUMERIC(12,2) NOT NULL CHECK (valor > 0),
    pagamento_id BIGINT REFERENCES movimentos_financeiros(id),
    chave UUID NOT NULL UNIQUE,
    motivo VARCHAR(255),
    autor_id BIGINT NOT NULL REFERENCES usuarios(id),
    criado_em TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_movimento_formato CHECK (
       (tipo = 'PAGAMENTO' AND cobranca_id IS NOT NULL AND metodo IS NOT NULL AND pagamento_id IS NULL)
       OR (tipo = 'ESTORNO' AND cobranca_id IS NOT NULL AND metodo IS NOT NULL AND pagamento_id IS NOT NULL AND motivo IS NOT NULL)
       OR (tipo = 'DESCONTO' AND cobranca_id IS NOT NULL AND metodo IS NULL AND pagamento_id IS NULL AND motivo IS NOT NULL)
       OR (tipo = 'DESPESA' AND cobranca_id IS NULL AND metodo IS NOT NULL AND pagamento_id IS NULL AND motivo IS NOT NULL)),
    CONSTRAINT ck_movimento_caixa CHECK ((caixa_id IS NOT NULL) = (metodo IS NOT DISTINCT FROM 'DINHEIRO'))
);
CREATE INDEX idx_movimento_cobranca ON movimentos_financeiros(cobranca_id,id);
CREATE INDEX idx_movimento_caixa ON movimentos_financeiros(caixa_id,id);
CREATE INDEX idx_movimento_data ON movimentos_financeiros(criado_em,id);
CREATE INDEX idx_movimento_pagamento ON movimentos_financeiros(pagamento_id);

CREATE FUNCTION proteger_movimentos_financeiros() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Histórico financeiro é somente inserção';
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER tg_movimento_imutavel BEFORE UPDATE OR DELETE ON movimentos_financeiros
FOR EACH ROW EXECUTE FUNCTION proteger_movimentos_financeiros();
CREATE TRIGGER tg_movimento_sem_truncate BEFORE TRUNCATE ON movimentos_financeiros
FOR EACH STATEMENT EXECUTE FUNCTION proteger_movimentos_financeiros();
CREATE TRIGGER tg_cobranca_imutavel BEFORE UPDATE OR DELETE ON cobrancas
FOR EACH ROW EXECUTE FUNCTION proteger_movimentos_financeiros();
CREATE TRIGGER tg_cobranca_sem_truncate BEFORE TRUNCATE ON cobrancas
FOR EACH STATEMENT EXECUTE FUNCTION proteger_movimentos_financeiros();
