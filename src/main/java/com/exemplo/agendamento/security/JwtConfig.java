package com.exemplo.agendamento.security;

import com.exemplo.agendamento.repository.SessaoRepository;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Clock;

@Configuration
@EnableConfigurationProperties({JwtProperties.class, SessaoProperties.class, LoginProperties.class})
public class JwtConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public JwtEncoder jwtEncoder(JwtProperties propriedades) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(chave(propriedades)));
    }

    /**
     * Valida assinatura, prazo e emissor e, por último, se a sessão do token está ativa e pertence ao usuário do
     * token. Papel e vínculos vêm do cadastro atual (ver {@link DecodificadorComSessaoAtiva}).
     */
    @Bean
    public JwtDecoder jwtDecoder(JwtProperties propriedades, SessaoRepository sessaoRepository, Clock clock) {
        NimbusJwtDecoder assinatura = NimbusJwtDecoder.withSecretKey(chave(propriedades))
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        assinatura.setJwtValidator(JwtValidators.createDefaultWithIssuer(propriedades.emissor()));
        return new DecodificadorComSessaoAtiva(assinatura, sessaoRepository, clock);
    }

    private static SecretKey chave(JwtProperties propriedades) {
        return new SecretKeySpec(propriedades.segredo().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }
}
