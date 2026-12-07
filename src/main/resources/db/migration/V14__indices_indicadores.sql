-- Índices para os filtros por período, sem alterar dados ou regras das migrations anteriores.
CREATE INDEX idx_consultas_inicio_medico_paciente ON consultas(inicio, medico_id, paciente_id);
CREATE INDEX idx_atendimentos_status_consulta ON atendimentos(status, consulta_id);
CREATE INDEX idx_movimentos_data_tipo ON movimentos_financeiros(criado_em, tipo);
