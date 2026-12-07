package com.exemplo.agendamento.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public final class FinanceiroDto {
    private FinanceiroDto() {}
    public enum Metodo { PIX, CARTAO, DINHEIRO }
    public record ProcedimentoRequest(@NotBlank @Size(max=120) String nome,
            @NotNull @Positive @Digits(integer=10,fraction=2) BigDecimal preco) {}
    public record Procedimento(Long id, String nome, BigDecimal preco) {}
    public record CobrancaRequest(@NotNull @Positive Long consultaId, @NotNull @Positive Long procedimentoId) {}
    public record Cobranca(Long id, Long consultaId, Long pacienteId, Long procedimentoId, BigDecimal valor,
                            BigDecimal descontos, BigDecimal pagos, BigDecimal saldo, String status) {}
    public record PagamentoRequest(@NotNull UUID chave, @NotNull Metodo metodo,
            @NotNull @Positive @Digits(integer=10,fraction=2) BigDecimal valor) {}
    public record AjusteRequest(@NotNull UUID chave, @NotNull @Positive @Digits(integer=10,fraction=2) BigDecimal valor,
            @NotBlank @Size(max=255) String motivo) {}
    public record DespesaRequest(@NotNull UUID chave, @NotNull Metodo metodo,
            @NotNull @Positive @Digits(integer=10,fraction=2) BigDecimal valor, @NotBlank @Size(max=255) String motivo) {}
    public record Movimento(Long id, Long cobrancaId, Long caixaId, String tipo, String metodo, BigDecimal valor,
                            Long pagamentoId, UUID chave, String motivo, Long autorId, OffsetDateTime criadoEm) {}
    public record CaixaRequest(@NotNull @PositiveOrZero @Digits(integer=10,fraction=2) BigDecimal saldoInicial) {}
    public record Caixa(Long id, BigDecimal saldoInicial, BigDecimal saldo, OffsetDateTime abertoEm,
                        OffsetDateTime fechadoEm, Long abertoPor, Long fechadoPor) {}
    public record Relatorio(BigDecimal recebimentos, BigDecimal estornos, BigDecimal despesas, BigDecimal saldo) {}
}
