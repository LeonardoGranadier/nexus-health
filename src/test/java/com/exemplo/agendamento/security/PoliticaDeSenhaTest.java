package com.exemplo.agendamento.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class PoliticaDeSenhaTest {

    private static final String EMAIL = "maria.souza@exemplo.com";

    @ParameterizedTest
    @ValueSource(strings = {"Senha-ficticia-1", "Rio7-Bonde-Azul", "Kx9#mPq2vLw4", "Çãoábê-Fictícia-9"})
    void aceitaSenhasFortes(String senha) {
        assertThat(PoliticaDeSenha.violacao(senha, EMAIL)).isEmpty();
    }

    @Test
    void recusaSenhaCurtaOuLonga() {
        assertThat(PoliticaDeSenha.violacao("Abc-defg-1", EMAIL)).hasValueSatisfying(m -> assertThat(m)
                .contains("de 12 a 72 caracteres"));
        assertThat(PoliticaDeSenha.violacao("Aa1" + "x".repeat(70), EMAIL)).isPresent();
        assertThat(PoliticaDeSenha.violacao(null, EMAIL)).isPresent();
    }

    @Test
    void contaOLimiteDoBcryptEmBytesNaoEmCaracteres() {
        // 40 caracteres, mas 77 bytes em UTF-8: o BCrypt ignoraria o que passa de 72 bytes
        String senha = "Aa1" + "é".repeat(37);
        assertThat(senha).hasSize(40);
        assertThat(PoliticaDeSenha.violacao(senha, EMAIL)).hasValueSatisfying(m -> assertThat(m).contains("bytes"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"somenteminusculas1", "SOMENTEMAIUSCULAS1", "SemNumeroNenhum-x"})
    void exigeMaiusculaMinusculaENumero(String senha) {
        assertThat(PoliticaDeSenha.violacao(senha, EMAIL)).hasValueSatisfying(m -> assertThat(m)
                .contains("maiúsculas, minúsculas e números"));
    }

    @Test
    void recusaSenhaRepetitiva() {
        assertThat(PoliticaDeSenha.violacao("Aa1Aa1Aa1Aa1Aa1", EMAIL)).hasValueSatisfying(m -> assertThat(m)
                .contains("repetitiva"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Password2030!", "Senha@123456", "Qwerty-123456", "Agendamento-2030",
            "Troque-Esta-Senha-1", "TROQUE-ESTA-SENHA-1a"})
    void recusaSenhasComunsOuDeExemplo(String senha) {
        assertThat(PoliticaDeSenha.violacao(senha, EMAIL)).hasValueSatisfying(m -> assertThat(m)
                .contains("comum ou de exemplo"));
    }

    @Test
    void recusaSenhaQueContemOEmail() {
        assertThat(PoliticaDeSenha.violacao("Maria.Souza-2030", EMAIL)).hasValueSatisfying(m -> assertThat(m)
                .contains("e-mail"));
        // nome curto demais no e-mail não restringe
        assertThat(PoliticaDeSenha.violacao("Ana-Bonde-Azul-7", "ana@exemplo.com")).isEmpty();
        assertThat(PoliticaDeSenha.violacao("Rio7-Bonde-Azul", null)).isEmpty();
    }
}
