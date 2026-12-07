-- Reagendamento de consultas: cada troca de horário grava o horário anterior e o novo.
-- A consulta continua sendo a mesma linha em "consultas" (mesmo id); o histórico é só de inserção.
CREATE TABLE consultas_historico_horarios (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    consulta_id     BIGINT       NOT NULL REFERENCES consultas (id),
    inicio_anterior TIMESTAMPTZ  NOT NULL,
    fim_anterior    TIMESTAMPTZ  NOT NULL,
    inicio_novo     TIMESTAMPTZ  NOT NULL,
    fim_novo        TIMESTAMPTZ  NOT NULL,
    motivo          VARCHAR(255),
    reagendada_em   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_historico_horarios_duracao_anterior CHECK (fim_anterior = inicio_anterior + INTERVAL '30 minutes'),
    CONSTRAINT ck_historico_horarios_duracao_nova CHECK (fim_novo = inicio_novo + INTERVAL '30 minutes'),
    CONSTRAINT ck_historico_horarios_horario_alterado CHECK (inicio_novo <> inicio_anterior)
);

CREATE INDEX idx_historico_horarios_consulta ON consultas_historico_horarios (consulta_id, reagendada_em);

-- O histórico não pode ser reescrito nem apagado, nem por escritas que não passem pela aplicação.
CREATE FUNCTION impedir_alteracao_historico_horarios() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'O histórico de horários das consultas não pode ser alterado nem excluído';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER tg_historico_horarios_somente_insercao
    BEFORE UPDATE OR DELETE ON consultas_historico_horarios
    FOR EACH ROW EXECUTE FUNCTION impedir_alteracao_historico_horarios();
