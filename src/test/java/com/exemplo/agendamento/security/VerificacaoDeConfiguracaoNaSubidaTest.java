package com.exemplo.agendamento.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VerificacaoDeConfiguracaoNaSubidaTest {

    private static final String SENHA_DO_BANCO = "Banco-Ficticio-7Qx";
    private static final String SENHA_DO_ADMIN = "Rio7-Bonde-Azul";

    private static MockEnvironment ambienteValido() {
        return new MockEnvironment()
                .withProperty("spring.datasource.username", "agendamento")
                .withProperty("spring.datasource.password", SENHA_DO_BANCO)
                .withProperty("app.seguranca.admin-inicial.email", "admin@exemplo.com")
                .withProperty("app.seguranca.admin-inicial.senha", SENHA_DO_ADMIN);
    }

    @Test
    void configuracaoValidaSobe() {
        assertThat(VerificacaoDeConfiguracaoNaSubida.problemas(ambienteValido())).isEmpty();
        assertThatCode(() -> verificar(ambienteValido())).doesNotThrowAnyException();
    }

    @Test
    void semCredenciaisDoBancoNaoSobe() {
        MockEnvironment ambiente = new MockEnvironment();
        assertThat(VerificacaoDeConfiguracaoNaSubida.problemas(ambiente))
                .containsExactly("defina DB_USERNAME", "defina DB_PASSWORD");
        assertThatThrownBy(() -> verificar(ambiente))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB_PASSWORD");
    }

    @Test
    void senhaDeExemploDoBancoNaoSobe() {
        MockEnvironment ambiente = ambienteValido()
                .withProperty("spring.datasource.password", "troque-esta-senha-do-banco");
        assertThatThrownBy(() -> verificar(ambiente))
                .hasMessageContaining("DB_PASSWORD é um valor de exemplo")
                .hasMessageNotContaining("troque-esta-senha-do-banco");
    }

    @Test
    void senhaDoAdminForaDaPoliticaNaoSobe() {
        MockEnvironment ambiente = ambienteValido()
                .withProperty("app.seguranca.admin-inicial.senha", "troque-esta-senha-1");
        assertThat(VerificacaoDeConfiguracaoNaSubida.problemas(ambiente))
                .singleElement().asString().startsWith("APP_ADMIN_SENHA ");
        assertThatThrownBy(() -> verificar(ambiente)).hasMessageNotContaining("troque-esta-senha-1");
    }

    @Test
    void semAdminInicialNaoExigeSenhaDoAdmin() {
        MockEnvironment ambiente = new MockEnvironment()
                .withProperty("spring.datasource.username", "agendamento")
                .withProperty("spring.datasource.password", SENHA_DO_BANCO);
        assertThat(VerificacaoDeConfiguracaoNaSubida.problemas(ambiente)).isEmpty();
    }

    private static void verificar(MockEnvironment ambiente) {
        VerificacaoDeConfiguracaoNaSubida verificacao = new VerificacaoDeConfiguracaoNaSubida();
        verificacao.setEnvironment(ambiente);
        verificacao.postProcessBeanFactory(new DefaultListableBeanFactory());
    }
}
