CREATE TABLE pacientes (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome            VARCHAR(120) NOT NULL,
    cpf             VARCHAR(11)  NOT NULL,
    email           VARCHAR(120) NOT NULL,
    telefone        VARCHAR(11),
    data_nascimento DATE         NOT NULL,
    criado_em       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_pacientes_cpf UNIQUE (cpf),
    CONSTRAINT uk_pacientes_email UNIQUE (email)
);

CREATE TABLE medicos (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome          VARCHAR(120) NOT NULL,
    crm           VARCHAR(12)  NOT NULL,
    especialidade VARCHAR(40)  NOT NULL,
    email         VARCHAR(120) NOT NULL,
    criado_em     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_medicos_crm UNIQUE (crm),
    CONSTRAINT uk_medicos_email UNIQUE (email)
);

CREATE TABLE consultas (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    paciente_id         BIGINT       NOT NULL REFERENCES pacientes (id),
    medico_id           BIGINT       NOT NULL REFERENCES medicos (id),
    inicio              TIMESTAMPTZ  NOT NULL,
    fim                 TIMESTAMPTZ  NOT NULL,
    status              VARCHAR(20)  NOT NULL,
    motivo_cancelamento VARCHAR(255),
    cancelada_em        TIMESTAMPTZ,
    criado_em           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    versao              BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_consultas_status CHECK (status IN ('AGENDADA', 'CANCELADA')),
    CONSTRAINT ck_consultas_duracao CHECK (fim = inicio + INTERVAL '30 minutes'),
    CONSTRAINT ck_consultas_cancelamento CHECK (
        (status = 'CANCELADA' AND cancelada_em IS NOT NULL)
        OR (status = 'AGENDADA' AND cancelada_em IS NULL)
    )
);

CREATE INDEX idx_consultas_medico_inicio ON consultas (medico_id, inicio);
CREATE INDEX idx_consultas_paciente_inicio ON consultas (paciente_id, inicio);
CREATE INDEX idx_consultas_status_inicio ON consultas (status, inicio);
