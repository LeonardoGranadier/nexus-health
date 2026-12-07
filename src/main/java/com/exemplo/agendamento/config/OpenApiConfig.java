package com.exemplo.agendamento.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    public static final String ESQUEMA_BEARER = "bearerAuth";

    @Bean
    public OpenAPI openApi() {
        return new OpenAPI()
                .components(new Components().addSecuritySchemes(ESQUEMA_BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")
                        .description("Access token obtido em POST /api/auth/login (validade de 15 minutos)")))
                .addSecurityItem(new SecurityRequirement().addList(ESQUEMA_BEARER))
                .info(new Info()
                .title("API de Agendamento de Consultas")
                .version("1.0.0")
                .description("""
                        Cadastro de pacientes e médicos, agendamento, cancelamento e listagem paginada de consultas.
                        Consultas duram 30 minutos; cancelamento até 2 horas antes do início.
                        Documentos legais versionados (termos de uso, política de privacidade): para agendar, o paciente
                        precisa ter aceitado a versão em vigor de cada documento; os aceites são permanentes.
                        Disponibilidade médica: agenda semanal (horários de atendimento e intervalos de almoço/descanso),
                        bloqueios, férias e feriados. Com a agenda definida, o médico só recebe consultas dentro da
                        disponibilidade (422 fora dela); consultas já agendadas nunca são alteradas pelas regras novas.
                        Os horários livres ficam em GET /api/medicos/{id}/horarios-disponiveis.
                        Autenticação: faça login em POST /api/auth/login, clique em "Authorize" e informe o accessToken.
                        Papéis: ADMIN (usuários, documentos legais e feriados), RECEPCAO (agendamentos e agendas),
                        MEDICO (própria agenda e disponibilidade)
                        e PACIENTE (próprios dados e consultas).
                        Prontuário eletrônico: evolução definitiva e adendos do médico responsável;
                        paciente lê seus próprios registros e administrador consulta com justificativa auditada.
                        Não há emissão de atestado/receita com assinatura digital nem recomendação clínica automática.
                        Notificações internas: confirmação, lembretes, reagendamento, cancelamento e chamada.
                        Paciente lê apenas as próprias notificações; ADMIN acompanha o estado dos envios.
                        Erros seguem o padrão RFC 9457 (application/problem+json)."""));
    }
}
