-- Disponibilidade dos médicos: horários de atendimento por dia da semana, intervalos (almoço e descanso),
-- bloqueios de agenda, férias e feriados.
--
-- Horários e intervalos são horas locais (fuso app.timezone). Bloqueios e férias são instantes (timestamptz);
-- feriados são datas, valem o dia inteiro no fuso da aplicação e para todos os médicos.
--
-- Compatibilidade: médicos que já existiam (e os novos, até a agenda ser definida) ficam com
-- agenda_configurada = FALSE e continuam sem restrição de disponibilidade. Definir a agenda semanal liga a regra
-- de vez para o médico. Nenhuma consulta existente é alterada por esta migration nem pelas regras novas.

ALTER TABLE medicos
    ADD COLUMN agenda_configurada BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE horarios_atendimento (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    medico_id   BIGINT      NOT NULL REFERENCES medicos (id),
    dia_semana  VARCHAR(10) NOT NULL,
    hora_inicio TIME        NOT NULL,
    hora_fim    TIME        NOT NULL,
    CONSTRAINT ck_horarios_atendimento_dia CHECK (dia_semana IN
        ('SEGUNDA', 'TERCA', 'QUARTA', 'QUINTA', 'SEXTA', 'SABADO', 'DOMINGO')),
    CONSTRAINT ck_horarios_atendimento_periodo CHECK (hora_fim > hora_inicio),
    CONSTRAINT ck_horarios_atendimento_minuto_exato CHECK (
        date_trunc('minute', hora_inicio) = hora_inicio AND date_trunc('minute', hora_fim) = hora_fim),
    -- dois períodos do mesmo médico no mesmo dia não podem se sobrepor (garantia final, mesmo sob concorrência)
    CONSTRAINT ex_horarios_atendimento_sem_sobreposicao
        EXCLUDE USING gist (medico_id WITH =, dia_semana WITH =,
            tsrange(DATE '2000-01-01' + hora_inicio, DATE '2000-01-01' + hora_fim, '[)') WITH &&)
);

CREATE TABLE intervalos_atendimento (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    medico_id   BIGINT      NOT NULL REFERENCES medicos (id),
    dia_semana  VARCHAR(10) NOT NULL,
    hora_inicio TIME        NOT NULL,
    hora_fim    TIME        NOT NULL,
    tipo        VARCHAR(20) NOT NULL,
    CONSTRAINT ck_intervalos_atendimento_dia CHECK (dia_semana IN
        ('SEGUNDA', 'TERCA', 'QUARTA', 'QUINTA', 'SEXTA', 'SABADO', 'DOMINGO')),
    CONSTRAINT ck_intervalos_atendimento_tipo CHECK (tipo IN ('ALMOCO', 'DESCANSO')),
    CONSTRAINT ck_intervalos_atendimento_periodo CHECK (hora_fim > hora_inicio),
    CONSTRAINT ck_intervalos_atendimento_minuto_exato CHECK (
        date_trunc('minute', hora_inicio) = hora_inicio AND date_trunc('minute', hora_fim) = hora_fim),
    CONSTRAINT ex_intervalos_atendimento_sem_sobreposicao
        EXCLUDE USING gist (medico_id WITH =, dia_semana WITH =,
            tsrange(DATE '2000-01-01' + hora_inicio, DATE '2000-01-01' + hora_fim, '[)') WITH &&)
);

CREATE INDEX idx_horarios_atendimento_medico ON horarios_atendimento (medico_id, dia_semana);
CREATE INDEX idx_intervalos_atendimento_medico ON intervalos_atendimento (medico_id, dia_semana);

-- Bloqueios pontuais e férias do médico, no intervalo [inicio, fim). Podem se sobrepor entre si.
CREATE TABLE bloqueios_agenda (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    medico_id        BIGINT       NOT NULL REFERENCES medicos (id),
    tipo             VARCHAR(20)  NOT NULL,
    inicio           TIMESTAMPTZ  NOT NULL,
    fim              TIMESTAMPTZ  NOT NULL,
    motivo           VARCHAR(255),
    criado_por_id    BIGINT       NOT NULL REFERENCES usuarios (id),
    criado_por_papel VARCHAR(20)  NOT NULL,
    criado_em        TIMESTAMPTZ  NOT NULL,
    CONSTRAINT ck_bloqueios_agenda_tipo CHECK (tipo IN ('BLOQUEIO', 'FERIAS')),
    CONSTRAINT ck_bloqueios_agenda_periodo CHECK (fim > inicio),
    CONSTRAINT ck_bloqueios_agenda_papel CHECK (criado_por_papel IN ('ADMIN', 'MEDICO', 'RECEPCAO', 'PACIENTE'))
);

CREATE INDEX idx_bloqueios_agenda_medico_periodo ON bloqueios_agenda
    USING gist (medico_id, tstzrange(inicio, fim, '[)'));

-- Feriados: o dia inteiro (fuso da aplicação) fica indisponível para todos os médicos com agenda configurada.
CREATE TABLE feriados (
    id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    data      DATE         NOT NULL,
    descricao VARCHAR(120) NOT NULL,
    criado_em TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_feriados_data UNIQUE (data)
);
