package com.exemplo.agendamento.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Optional;

/**
 * Contador de falhas de login por chave (tabela {@code tentativas_login}). O incremento é um upsert atômico: falhas
 * simultâneas da mesma chave não se perdem.
 */
@Repository
public class TentativaLoginRepository {

    /**
     * Janela vencida (começou em {@code :inicioJanelaValida} ou antes) recomeça a contagem em 1. Ao atingir o limite,
     * grava o fim do bloqueio.
     */
    private static final String REGISTRAR_FALHA = """
            INSERT INTO tentativas_login AS t (chave, falhas, janela_inicio, bloqueado_ate)
            VALUES (:chave, 1, :agora, CASE WHEN 1 >= :limite THEN CAST(:bloqueadoAte AS timestamptz) END)
            ON CONFLICT (chave) DO UPDATE SET
                falhas = CASE WHEN t.janela_inicio <= :inicioJanelaValida THEN 1 ELSE t.falhas + 1 END,
                janela_inicio = CASE WHEN t.janela_inicio <= :inicioJanelaValida THEN EXCLUDED.janela_inicio
                                     ELSE t.janela_inicio END,
                bloqueado_ate = CASE
                    WHEN (CASE WHEN t.janela_inicio <= :inicioJanelaValida THEN 1 ELSE t.falhas + 1 END) >= :limite
                        THEN CAST(:bloqueadoAte AS timestamptz)
                    ELSE t.bloqueado_ate END
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public TentativaLoginRepository(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    /** Fim do bloqueio mais distante entre as chaves, se alguma estiver bloqueada em {@code agora}. */
    public Optional<Instant> bloqueadoAte(Collection<String> chaves, Instant agora) {
        if (chaves.isEmpty()) {
            return Optional.empty();
        }
        OffsetDateTime fim = jdbc.queryForObject("""
                        SELECT max(bloqueado_ate) FROM tentativas_login
                        WHERE chave IN (:chaves) AND bloqueado_ate > :agora
                        """,
                new MapSqlParameterSource("chaves", chaves).addValue("agora", utc(agora)),
                OffsetDateTime.class);
        return Optional.ofNullable(fim).map(OffsetDateTime::toInstant);
    }

    public void registrarFalha(String chave, int limite, Duration janela, Duration bloqueio, Instant agora) {
        jdbc.update(REGISTRAR_FALHA, new MapSqlParameterSource()
                .addValue("chave", chave)
                .addValue("agora", utc(agora))
                .addValue("limite", limite)
                .addValue("inicioJanelaValida", utc(agora.minus(janela)))
                .addValue("bloqueadoAte", utc(agora.plus(bloqueio))));
    }

    public void limpar(String chave) {
        jdbc.update("DELETE FROM tentativas_login WHERE chave = :chave", new MapSqlParameterSource("chave", chave));
    }

    private static OffsetDateTime utc(Instant instante) {
        return instante.atOffset(ZoneOffset.UTC);
    }
}
