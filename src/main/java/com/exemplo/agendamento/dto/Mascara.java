package com.exemplo.agendamento.dto;

/**
 * Mascaramento de dados pessoais; a exposição de dados completos depende da permissão e da finalidade.
 */
public final class Mascara {

    private Mascara() {
    }

    /** 123.456.789-09 → ***.456.789-** */
    public static String cpf(String cpf) {
        if (cpf == null) {
            return null;
        }
        String digitos = cpf.replaceAll("\\D", "");
        if (digitos.length() != 11) {
            return "***";
        }
        return "***." + digitos.substring(3, 6) + "." + digitos.substring(6, 9) + "-**";
    }

    /** maria.souza@exemplo.com → m***@exemplo.com */
    public static String email(String email) {
        if (email == null) {
            return null;
        }
        int arroba = email.indexOf('@');
        if (arroba <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(arroba);
    }

    /** Mantém só os 4 últimos dígitos: (11) 98765-4321 → *******4321 */
    public static String telefone(String telefone) {
        if (telefone == null) {
            return null;
        }
        String digitos = telefone.replaceAll("\\D", "");
        if (digitos.length() <= 4) {
            return "****";
        }
        return "*".repeat(digitos.length() - 4) + digitos.substring(digitos.length() - 4);
    }
}
