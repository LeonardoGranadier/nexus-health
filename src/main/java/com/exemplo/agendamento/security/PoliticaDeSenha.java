package com.exemplo.agendamento.security;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Política de senha: de 12 a 72 caracteres (e no máximo 72 bytes UTF-8, o limite do BCrypt), com letra maiúscula,
 * minúscula e número; não pode ser uma senha comum ou de exemplo, repetitiva, nem conter o nome do e-mail.
 * Vale para o cadastro de usuários e para o administrador inicial.
 */
public final class PoliticaDeSenha {

    public static final int TAMANHO_MINIMO = 12;
    public static final int TAMANHO_MAXIMO = 72;
    static final int CARACTERES_DISTINTOS_MINIMOS = 6;
    static final int TAMANHO_MINIMO_NOME_DO_EMAIL = 4;

    /**
     * Palavras das senhas mais usadas (listas públicas de senhas vazadas). Comparadas só com as letras da senha:
     * "Password2030!" e "Senha@123456" caem aqui.
     */
    private static final Set<String> PALAVRAS_COMUNS = Set.of(
            "password", "passw", "senha", "minhasenha", "senhaforte", "mudar", "mudarsenha", "trocar", "troque",
            "qwerty", "qwertyuiop", "asdfgh", "zxcvbn", "abc", "abcd", "abcdef", "admin", "administrador",
            "welcome", "bemvindo", "letmein", "iloveyou", "teamo", "brasil", "dragon", "monkey", "master",
            "teste", "test", "usuario", "user", "login", "default", "agendamento", "nexus", "nexushealth");

    private PoliticaDeSenha() {
    }

    /** Motivo da recusa, ou vazio se a senha cumpre a política. {@code email} é opcional. */
    public static Optional<String> violacao(String senha, String email) {
        if (senha == null || senha.length() < TAMANHO_MINIMO || senha.length() > TAMANHO_MAXIMO) {
            return Optional.of("deve ter de " + TAMANHO_MINIMO + " a " + TAMANHO_MAXIMO + " caracteres");
        }
        if (senha.getBytes(StandardCharsets.UTF_8).length > TAMANHO_MAXIMO) {
            return Optional.of("deve ter no máximo " + TAMANHO_MAXIMO + " bytes (acentos e símbolos ocupam mais)");
        }
        if (senha.chars().noneMatch(Character::isUpperCase) || senha.chars().noneMatch(Character::isLowerCase)
                || senha.chars().noneMatch(Character::isDigit)) {
            return Optional.of("deve conter letras maiúsculas, minúsculas e números");
        }
        if (senha.chars().distinct().count() < CARACTERES_DISTINTOS_MINIMOS) {
            return Optional.of("é repetitiva demais");
        }
        String minuscula = senha.toLowerCase(Locale.ROOT);
        String letras = minuscula.replaceAll("\\P{L}", "");
        if (PALAVRAS_COMUNS.contains(letras) || ValoresDeExemplo.ehExemplo(senha)) {
            return Optional.of("é comum ou de exemplo; escolha uma senha menos previsível");
        }
        String nome = nomeDoEmail(email);
        if (nome.length() >= TAMANHO_MINIMO_NOME_DO_EMAIL && minuscula.contains(nome)) {
            return Optional.of("não pode conter o e-mail");
        }
        return Optional.empty();
    }

    private static String nomeDoEmail(String email) {
        if (email == null) {
            return "";
        }
        String normalizado = email.trim().toLowerCase(Locale.ROOT);
        int arroba = normalizado.indexOf('@');
        return arroba < 0 ? normalizado : normalizado.substring(0, arroba);
    }
}
