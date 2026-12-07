package com.exemplo.agendamento.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class DashboardDto {
    private DashboardDto() {}
    public record Operacional(LocalDate de, LocalDate ate, Long pacientesCadastrados, Long medicosCadastrados,
            long totalConsultas, long agendadas, long emAndamento, long realizadas, long canceladas, long ausencias,
            BigDecimal taxaAusenciaPercentual, BigDecimal esperaMediaMinutos, BigDecimal atendimentoMedioMinutos) {}
    public record Especialidade(String especialidade, long consultas) {}
    public record Ocupacao(long vagasConfiguradas, long vagasOcupadas, BigDecimal percentual) {}
    public record DiaFinanceiro(LocalDate data, BigDecimal receitas, BigDecimal estornos, BigDecimal despesas,
                                 BigDecimal saldo) {}
    public record Financeiro(LocalDate de, LocalDate ate, BigDecimal receitas, BigDecimal estornos,
                            BigDecimal despesas, BigDecimal saldo, BigDecimal contasAReceber,
                            List<DiaFinanceiro> serieDiaria) {}
}
