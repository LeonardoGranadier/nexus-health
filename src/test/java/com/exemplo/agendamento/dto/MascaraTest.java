package com.exemplo.agendamento.dto;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MascaraTest {

    @Test
    void cpfMantemSoOsDigitosDoMeio() {
        assertThat(Mascara.cpf("123.456.789-09")).isEqualTo("***.456.789-**");
        assertThat(Mascara.cpf("12345678909")).isEqualTo("***.456.789-**");
    }

    @Test
    void cpfComFormatoInesperadoViraSoAsteriscos() {
        assertThat(Mascara.cpf("123.456")).isEqualTo("***");
        assertThat(Mascara.cpf("123456789012")).isEqualTo("***");
        assertThat(Mascara.cpf("")).isEqualTo("***");
        assertThat(Mascara.cpf("abc")).isEqualTo("***");
    }

    @Test
    void emailMantemPrimeiraLetraEDominio() {
        assertThat(Mascara.email("maria.souza@exemplo.com")).isEqualTo("m***@exemplo.com");
        assertThat(Mascara.email("a@exemplo.com")).isEqualTo("a***@exemplo.com");
    }

    @Test
    void emailSemArrobaOuSemUsuarioViraSoAsteriscos() {
        assertThat(Mascara.email("sem-arroba.exemplo.com")).isEqualTo("***");
        assertThat(Mascara.email("@exemplo.com")).isEqualTo("***");
        assertThat(Mascara.email("")).isEqualTo("***");
    }

    @Test
    void telefoneMantemSoOsQuatroUltimosDigitos() {
        assertThat(Mascara.telefone("(11) 98765-4321")).isEqualTo("*******4321");
        assertThat(Mascara.telefone("11987654321")).isEqualTo("*******4321");
        assertThat(Mascara.telefone("3333-4321")).isEqualTo("****4321");
    }

    @Test
    void telefoneCurtoOuSemDigitosViraSoAsteriscos() {
        assertThat(Mascara.telefone("4321")).isEqualTo("****");
        assertThat(Mascara.telefone("")).isEqualTo("****");
        assertThat(Mascara.telefone("sem telefone")).isEqualTo("****");
    }

    @Test
    void nulosContinuamNulos() {
        assertThat(Mascara.cpf(null)).isNull();
        assertThat(Mascara.email(null)).isNull();
        assertThat(Mascara.telefone(null)).isNull();
    }

    @Test
    void respostasMascaradasUsamAMascara() {
        var paciente = new PacienteResponse(1L, "Maria Fictícia", "12345678909", "maria@exemplo.com",
                null, null);

        assertThat(paciente.mascarado())
                .isEqualTo(new PacienteResponse(1L, "Maria Fictícia", "***.456.789-**", "m***@exemplo.com",
                        null, null));
    }
}
