package com.exemplo.agendamento.support;

import java.util.concurrent.atomic.AtomicInteger;

/** Gera dados fictícios e válidos (CPF com dígitos verificadores corretos, CRM e e-mails únicos). */
public final class DadosFicticios {

    private static final AtomicInteger SEQUENCIA = new AtomicInteger(100_000);

    private DadosFicticios() {
    }

    public static int proximo() {
        return SEQUENCIA.incrementAndGet();
    }

    public static String cpf() {
        String base = String.format("%09d", 100_000_000 + proximo());
        int d1 = digito(base, 10);
        int d2 = digito(base + d1, 11);
        return base + d1 + d2;
    }

    public static String crm() {
        return proximo() + "/SP";
    }

    public static String email(String prefixo) {
        return prefixo + "." + proximo() + "@exemplo.com";
    }

    private static int digito(String numeros, int pesoInicial) {
        int soma = 0;
        for (int i = 0; i < numeros.length(); i++) {
            soma += (numeros.charAt(i) - '0') * (pesoInicial - i);
        }
        int resto = soma % 11;
        return resto < 2 ? 0 : 11 - resto;
    }
}
