package com.exemplo.agendamento.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ValoresDeExemploTest {

    @ParameterizedTest
    @ValueSource(strings = {"troque-por-um-segredo-aleatorio-de-pelo-menos-32-bytes", "troque-esta-senha-1",
            "TROQUE-ESTA-SENHA-1", " agendamento ", "changeme", "minha-senha-de-exemplo", "your-secret-here"})
    void reconheceValoresDeExemplo(String valor) {
        assertThat(ValoresDeExemplo.ehExemplo(valor)).isTrue();
    }

    @Test
    void naoConfundeValorAleatorioComExemplo() {
        assertThat(ValoresDeExemplo.ehExemplo(aleatorio())).isFalse();
        assertThat(ValoresDeExemplo.ehExemplo(null)).isFalse();
    }

    @Test
    void segredoDoArquivoDeExemploImpedeASubida() {
        assertThatThrownBy(() -> jwt("troque-por-um-segredo-aleatorio-de-pelo-menos-32-bytes"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("APP_JWT_SECRET")
                .hasMessageNotContaining("troque-por");
    }

    @Test
    void segredoPrevisivelImpedeASubida() {
        assertThatThrownBy(() -> jwt("a".repeat(64))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> jwt("0123456701234567012345670123456701234567"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void segredoCurtoImpedeASubida() {
        assertThatThrownBy(() -> jwt("Kx9#mPq2vLw4-curto")).hasMessageContaining("32 bytes");
    }

    @Test
    void segredoAleatorioEAceito() {
        assertThatCode(() -> jwt(aleatorio())).doesNotThrowAnyException();
    }

    private static JwtProperties jwt(String segredo) {
        return new JwtProperties(segredo, "agendamento-consultas", Duration.ofMinutes(15), Duration.ofDays(7));
    }

    private static String aleatorio() {
        byte[] bytes = new byte[48];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
