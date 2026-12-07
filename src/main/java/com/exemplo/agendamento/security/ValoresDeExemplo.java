package com.exemplo.agendamento.security;

import java.util.Locale;
import java.util.Set;

/**
 * Reconhece segredos e senhas de exemplo (os do {@code .env.exemplo}, do compose antigo e marcadores como
 * "troque" ou "changeme"). A aplicação recusa subir com eles: quem copia o arquivo de exemplo sem editar não fica
 * com segredo público.
 */
public final class ValoresDeExemplo {

    /** Valores exatos já publicados no repositório (comparação sem diferenciar maiúsculas). */
    private static final Set<String> CONHECIDOS = Set.of(
            "troque-por-um-segredo-aleatorio-de-pelo-menos-32-bytes",
            "troque-esta-senha-1",
            "agendamento",
            "password",
            "senha",
            "secret",
            "admin");

    /** Trechos que indicam texto de exemplo, nunca um valor real. */
    private static final Set<String> MARCADORES = Set.of(
            "troque", "trocar", "change-me", "changeme", "change_me", "exemplo", "example", "placeholder",
            "seu-segredo", "your-secret");

    /** Segredo aleatório de 32 bytes ou mais tem bem mais que isso de caracteres distintos. */
    static final int VARIEDADE_MINIMA_SEGREDO = 10;

    private ValoresDeExemplo() {
    }

    /** Valor publicado ou com cara de exemplo. */
    public static boolean ehExemplo(String valor) {
        if (valor == null) {
            return false;
        }
        String normalizado = valor.trim().toLowerCase(Locale.ROOT);
        return CONHECIDOS.contains(normalizado) || MARCADORES.stream().anyMatch(normalizado::contains);
    }

    /** Segredo de exemplo ou com pouca variedade de caracteres (ex.: "aaaa…", "0123456789abcdef…" repetido). */
    public static boolean segredoFraco(String segredo) {
        return ehExemplo(segredo) || segredo.chars().distinct().count() < VARIEDADE_MINIMA_SEGREDO;
    }
}
