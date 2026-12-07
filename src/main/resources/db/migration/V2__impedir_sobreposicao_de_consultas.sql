-- Garantia final contra horários sobrepostos, mesmo sob concorrência:
-- o PostgreSQL rejeita qualquer consulta AGENDADA cujo intervalo [inicio, fim)
-- se sobreponha a outra do mesmo médico ou do mesmo paciente.
-- Consultas CANCELADAS ficam fora da restrição (permanecem no histórico e liberam o horário).
CREATE EXTENSION IF NOT EXISTS btree_gist;

ALTER TABLE consultas
    ADD CONSTRAINT ex_consultas_medico_sem_sobreposicao
        EXCLUDE USING gist (medico_id WITH =, tstzrange(inicio, fim, '[)') WITH &&)
        WHERE (status = 'AGENDADA');

ALTER TABLE consultas
    ADD CONSTRAINT ex_consultas_paciente_sem_sobreposicao
        EXCLUDE USING gist (paciente_id WITH =, tstzrange(inicio, fim, '[)') WITH &&)
        WHERE (status = 'AGENDADA');
