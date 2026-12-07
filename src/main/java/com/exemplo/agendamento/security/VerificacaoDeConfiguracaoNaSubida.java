package com.exemplo.agendamento.security;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Recusa a subida, antes de conectar ao banco ou criar qualquer bean, quando uma credencial está ausente ou é a de
 * exemplo: senha do banco ({@code DB_PASSWORD}) e senha do administrador inicial ({@code APP_ADMIN_SENHA}, se
 * definida). O segredo JWT é verificado em {@link JwtProperties}. As mensagens citam só o nome da variável, nunca
 * o valor.
 */
@Component
public class VerificacaoDeConfiguracaoNaSubida implements BeanFactoryPostProcessor, EnvironmentAware {

    private Environment ambiente;

    @Override
    public void setEnvironment(Environment ambiente) {
        this.ambiente = ambiente;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        List<String> problemas = problemas(ambiente);
        if (!problemas.isEmpty()) {
            throw new IllegalStateException("Configuração insegura: " + String.join("; ", problemas));
        }
    }

    static List<String> problemas(Environment ambiente) {
        List<String> problemas = new ArrayList<>();
        String usuarioDoBanco = ambiente.getProperty("spring.datasource.username", "");
        String senhaDoBanco = ambiente.getProperty("spring.datasource.password", "");
        if (usuarioDoBanco.isBlank()) {
            problemas.add("defina DB_USERNAME");
        }
        if (senhaDoBanco.isBlank()) {
            problemas.add("defina DB_PASSWORD");
        } else if (ValoresDeExemplo.ehExemplo(senhaDoBanco)) {
            problemas.add("DB_PASSWORD é um valor de exemplo; use uma senha própria");
        }
        String senhaDoAdmin = ambiente.getProperty("app.seguranca.admin-inicial.senha", "");
        if (!senhaDoAdmin.isBlank()) {
            String emailDoAdmin = ambiente.getProperty("app.seguranca.admin-inicial.email", "");
            PoliticaDeSenha.violacao(senhaDoAdmin, emailDoAdmin)
                    .ifPresent(motivo -> problemas.add("APP_ADMIN_SENHA " + motivo));
        }
        return problemas;
    }
}
