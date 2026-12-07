-- Não encerra atendimentos históricos. Havendo duplicidade, a migração deve falhar
-- e a equipe deve regularizar os atendimentos pela versão anterior antes de tentar novamente.
CREATE UNIQUE INDEX uk_atendimentos_medico_ocupado
    ON atendimentos (medico_id)
    WHERE status IN ('CHAMADO', 'EM_ATENDIMENTO');

CREATE INDEX idx_atendimentos_pendentes_medico
    ON atendimentos (medico_id, consulta_id)
    WHERE status IN ('AGUARDANDO', 'CHAMADO', 'EM_ATENDIMENTO');
