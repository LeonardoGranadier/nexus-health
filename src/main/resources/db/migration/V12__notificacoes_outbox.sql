ALTER TABLE consultas ADD CONSTRAINT uk_consultas_id_paciente UNIQUE (id, paciente_id);
CREATE TABLE notificacao_outbox (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    consulta_id BIGINT NOT NULL REFERENCES consultas(id),
    paciente_id BIGINT NOT NULL REFERENCES pacientes(id),
    tipo VARCHAR(30) NOT NULL CHECK (tipo IN ('AGENDADA','REAGENDADA','CANCELADA','LEMBRETE_24H','LEMBRETE_2H','PACIENTE_CHAMADO')),
    revisao BIGINT NOT NULL,
    inicio_consulta TIMESTAMPTZ NOT NULL,
    criado_em TIMESTAMPTZ NOT NULL,
    disponivel_em TIMESTAMPTZ NOT NULL,
    estado VARCHAR(20) NOT NULL DEFAULT 'PENDENTE' CHECK (estado IN ('PENDENTE','ENVIADA','DESCARTADA','FALHA')),
    tentativas INTEGER NOT NULL DEFAULT 0 CHECK (tentativas BETWEEN 0 AND 5),
    processado_em TIMESTAMPTZ,
    erro_codigo VARCHAR(40) CHECK (erro_codigo = 'ENTREGA_INTERNA'),
    CONSTRAINT uk_notificacao_evento UNIQUE (consulta_id, tipo, revisao),
    CONSTRAINT fk_notificacao_consulta_paciente FOREIGN KEY (consulta_id,paciente_id)
        REFERENCES consultas(id,paciente_id),
    CONSTRAINT ck_notificacao_estado CHECK (
        (estado = 'PENDENTE' AND processado_em IS NULL)
        OR (estado <> 'PENDENTE' AND processado_em IS NOT NULL)),
    CONSTRAINT ck_notificacao_falha CHECK (estado <> 'FALHA' OR tentativas = 5)
);
CREATE INDEX idx_notificacao_outbox_pendente ON notificacao_outbox(disponivel_em, id) WHERE estado = 'PENDENTE';
CREATE INDEX idx_notificacao_outbox_paciente ON notificacao_outbox(paciente_id, id DESC);
CREATE INDEX idx_notificacao_outbox_estado ON notificacao_outbox(estado, id DESC);

-- O id da mensagem é o id do evento: repetir a entrega não cria outra notificação.
CREATE TABLE notificacoes (
    id BIGINT PRIMARY KEY REFERENCES notificacao_outbox(id),
    entregue_em TIMESTAMPTZ NOT NULL,
    lida_em TIMESTAMPTZ,
    CONSTRAINT ck_notificacao_lida CHECK (lida_em IS NULL OR lida_em >= entregue_em)
);

-- Consultas já existentes recebem somente lembretes futuros; não geramos confirmação retroativa.
INSERT INTO notificacao_outbox(consulta_id,paciente_id,tipo,revisao,inicio_consulta,criado_em,disponivel_em)
SELECT c.id,c.paciente_id,l.tipo,c.versao,c.inicio,now(),c.inicio - l.antecedencia
FROM consultas c
CROSS JOIN (VALUES ('LEMBRETE_24H', interval '24 hours'), ('LEMBRETE_2H', interval '2 hours')) l(tipo,antecedencia)
WHERE c.status = 'AGENDADA' AND c.inicio - l.antecedencia >= now()
AND NOT EXISTS (SELECT 1 FROM atendimentos a WHERE a.consulta_id = c.id)
ON CONFLICT (consulta_id,tipo,revisao) DO NOTHING;
