package com.exemplo.agendamento.service;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class DashboardServiceTest {
    @Test
    void percentualArredondaESemDenominadorEIndefinido(){
        assertThat(DashboardService.percentual(1,3)).isEqualByComparingTo("33.33");
        assertThat(DashboardService.percentual(0,0)).isNull();
    }
}
