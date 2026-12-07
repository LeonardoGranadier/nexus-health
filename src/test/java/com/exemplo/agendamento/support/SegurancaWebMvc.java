package com.exemplo.agendamento.support;

import com.exemplo.agendamento.security.SecurityConfig;
import org.mockito.Mockito;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * Regras de segurança reais nos testes {@code @WebMvcTest}. O usuário vem de {@link ComUsuario}; o decoder de JWT é
 * um mock (token enviado no cabeçalho é recusado), já que o slice não carrega banco nem sessões.
 */
@TestConfiguration
@Import(SecurityConfig.class)
public class SegurancaWebMvc {

    @Bean
    JwtDecoder jwtDecoder() {
        return Mockito.mock(JwtDecoder.class);
    }
}
