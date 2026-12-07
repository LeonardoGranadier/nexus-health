package com.exemplo.agendamento.support;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * PostgreSQL real (binário oficial) iniciado uma única vez por execução de testes.
 * Não exige Docker; as migrations do Flyway rodam sobre ele exatamente como em produção.
 */
public final class PostgresEmbarcado {

    private static final EmbeddedPostgres INSTANCIA = iniciar();

    private PostgresEmbarcado() {
    }

    public static String jdbcUrl() {
        return INSTANCIA.getJdbcUrl("postgres", "postgres");
    }

    private static EmbeddedPostgres iniciar() {
        try {
            EmbeddedPostgres pg = EmbeddedPostgres.builder().start();
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    pg.close();
                } catch (IOException ignored) {
                    // encerramento da JVM
                }
            }));
            return pg;
        } catch (IOException e) {
            throw new UncheckedIOException("Falha ao iniciar PostgreSQL embarcado", e);
        }
    }
}
