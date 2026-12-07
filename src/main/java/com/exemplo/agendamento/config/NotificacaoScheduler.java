package com.exemplo.agendamento.config;

import com.exemplo.agendamento.service.NotificacaoProcessador;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.notificacoes.scheduler-habilitado", havingValue = "true", matchIfMissing = true)
public class NotificacaoScheduler {
    private final NotificacaoProcessador processador;
    public NotificacaoScheduler(NotificacaoProcessador processador) { this.processador = processador; }

    @Scheduled(fixedDelayString = "${app.notificacoes.intervalo-ms:1000}")
    public void processar() {
        for (int i = 0; i < 20 && processador.processarUm(); i++) {
            // Lote limitado; cada evento tem sua própria transação.
        }
    }
}
