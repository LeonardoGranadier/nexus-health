package com.exemplo.agendamento.security;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * API sem estado: cada requisição traz o access token no cabeçalho {@code Authorization: Bearer}.
 * <p>
 * As regras por URL definem quais papéis chegam a cada endpoint; a propriedade dos dados (paciente só vê o que é
 * dele, médico só a própria agenda) é verificada nos controllers e serviços com o {@link UsuarioLogado}.
 * Erros 401/403 saem no mesmo formato RFC 9457 do restante da API, pelo {@code GlobalExceptionHandler}.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String ADMIN = "ADMIN";
    private static final String RECEPCAO = "RECEPCAO";
    private static final String MEDICO = "MEDICO";
    private static final String PACIENTE = "PACIENTE";

    @Bean
    public SecurityFilterChain filtroDeSeguranca(
            HttpSecurity http,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolvedorDeErros) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                .logout(logout -> logout.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // públicos
                        .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/renovacao").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/documentos-legais/vigentes").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/dashboard/operacional").hasAnyRole(ADMIN, RECEPCAO, MEDICO, PACIENTE)
                        .requestMatchers(HttpMethod.GET, "/api/dashboard/especialidades").hasAnyRole(ADMIN, RECEPCAO)
                        .requestMatchers(HttpMethod.GET, "/api/dashboard/ocupacao").hasAnyRole(ADMIN, RECEPCAO, MEDICO)
                        .requestMatchers(HttpMethod.GET, "/api/dashboard/financeiro", "/api/dashboard/financeiro.csv").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/financeiro/cobrancas", "/api/financeiro/cobrancas/*").hasAnyRole(ADMIN, RECEPCAO, PACIENTE)
                        .requestMatchers(HttpMethod.GET, "/api/financeiro/procedimentos", "/api/financeiro/cobrancas/*/movimentos").hasAnyRole(ADMIN, RECEPCAO)
                        .requestMatchers(HttpMethod.POST, "/api/financeiro/cobrancas", "/api/financeiro/cobrancas/*/pagamentos").hasAnyRole(ADMIN, RECEPCAO)
                        .requestMatchers("/api/financeiro/**").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/notificacoes/envios").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/notificacoes").hasRole(PACIENTE)
                        .requestMatchers(HttpMethod.PATCH, "/api/notificacoes/*/lida").hasRole(PACIENTE)
                        // administração: usuários, documentos legais e cadastro de médicos
                        .requestMatchers("/api/usuarios/**").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.POST, "/api/documentos-legais/**").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/documentos-legais").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/documentos-legais/*").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/medicos").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/medicos", "/api/medicos/*").authenticated()
                        // disponibilidade: agenda, bloqueios e férias pela equipe ou pelo próprio médico (checado no
                        // serviço); horários livres e feriados visíveis a todos; feriados cadastrados só pelo ADMIN
                        .requestMatchers(HttpMethod.GET, "/api/medicos/*/horarios-disponiveis").authenticated()
                        .requestMatchers("/api/medicos/*/agenda-semanal", "/api/medicos/*/bloqueios",
                                "/api/medicos/*/bloqueios/*", "/api/medicos/*/ferias")
                        .hasAnyRole(ADMIN, RECEPCAO, MEDICO)
                        .requestMatchers(HttpMethod.GET, "/api/feriados").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/feriados").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.DELETE, "/api/feriados/*").hasRole(ADMIN)
                        // pacientes: cadastro e listagem pela equipe; o paciente acessa só o próprio cadastro
                        .requestMatchers(HttpMethod.GET, "/api/pacientes/*/prontuario").hasAnyRole(MEDICO, PACIENTE)
                        .requestMatchers(HttpMethod.POST, "/api/pacientes/*/prontuario/acesso-administrativo").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.POST, "/api/atendimentos/*/prontuario", "/api/prontuarios/*/adendos")
                        .hasRole(MEDICO)
                        .requestMatchers("/api/pacientes/*/prontuario/**", "/api/prontuarios/**",
                                "/api/atendimentos/*/prontuario/**").denyAll()
                        .requestMatchers(HttpMethod.POST, "/api/pacientes/*/dados-completos").hasAnyRole(ADMIN, RECEPCAO)
                        .requestMatchers(HttpMethod.GET, "/api/pacientes/*/auditoria").hasRole(ADMIN)
                        .requestMatchers(HttpMethod.PUT, "/api/pacientes/*").hasAnyRole(ADMIN, RECEPCAO)
                        .requestMatchers(HttpMethod.POST, "/api/pacientes").hasAnyRole(ADMIN, RECEPCAO)
                        .requestMatchers(HttpMethod.GET, "/api/pacientes").hasAnyRole(ADMIN, RECEPCAO)
                        .requestMatchers("/api/pacientes/*", "/api/pacientes/*/aceites", "/api/pacientes/*/aceites/**")
                        .hasAnyRole(ADMIN, RECEPCAO, PACIENTE)
                        // check-in pela equipe; fila e andamento do atendimento pela equipe ou pelo médico da fila
                        // (checado no serviço)
                        .requestMatchers(HttpMethod.POST, "/api/consultas/*/check-in").hasAnyRole(ADMIN, RECEPCAO)
                        .requestMatchers(HttpMethod.GET, "/api/medicos/*/fila").hasAnyRole(ADMIN, RECEPCAO, MEDICO)
                        .requestMatchers(HttpMethod.POST, "/api/medicos/*/fila/chamar-proximo")
                        .hasAnyRole(ADMIN, RECEPCAO, MEDICO)
                        .requestMatchers("/api/atendimentos/**").hasAnyRole(ADMIN, RECEPCAO, MEDICO)
                        // consultas: leitura para todos os papéis (filtrada por dono); alterações sem o médico
                        .requestMatchers(HttpMethod.GET, "/api/consultas", "/api/consultas/**").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/consultas", "/api/consultas/*/cancelamento",
                                "/api/consultas/*/reagendamento").hasAnyRole(ADMIN, RECEPCAO, PACIENTE)
                        .requestMatchers("/api/auth/**").authenticated()
                        .anyRequest().denyAll())
                .oauth2ResourceServer(rs -> rs
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(
                                token -> new UsuarioAutenticado(TokenService.usuarioDe(token), token.getTokenValue())))
                        .authenticationEntryPoint((req, res, ex) -> resolvedorDeErros.resolveException(req, res, null, ex))
                        .accessDeniedHandler((req, res, ex) -> resolvedorDeErros.resolveException(req, res, null, ex)))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> resolvedorDeErros.resolveException(req, res, null, ex))
                        .accessDeniedHandler((req, res, ex) -> resolvedorDeErros.resolveException(req, res, null, ex)));
        return http.build();
    }
}
