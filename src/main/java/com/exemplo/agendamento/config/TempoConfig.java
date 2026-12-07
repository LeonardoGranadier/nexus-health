package com.exemplo.agendamento.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class TempoConfig {

    /** Relógio injetável: permite testar regras de tempo (passado, 2h de antecedência) de forma determinística. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public ZoneId zonaDeExibicao(@Value("${app.timezone:America/Sao_Paulo}") String zona) {
        return ZoneId.of(zona);
    }
}
