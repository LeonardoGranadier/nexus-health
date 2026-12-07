package com.exemplo.agendamento.service;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.assertj.core.api.Assertions.assertThat;

class FinanceiroServiceTest {
    @Test
    void distingueCobrancaPendenteParcialQuitada() {
        assertThat(FinanceiroService.statusCobranca(new BigDecimal("100.00"), BigDecimal.ZERO)).isEqualTo("PENDENTE");
        assertThat(FinanceiroService.statusCobranca(new BigDecimal("40.00"), new BigDecimal("60.00"))).isEqualTo("PARCIAL");
        assertThat(FinanceiroService.statusCobranca(BigDecimal.ZERO, new BigDecimal("60.00"))).isEqualTo("QUITADA");
    }
}
