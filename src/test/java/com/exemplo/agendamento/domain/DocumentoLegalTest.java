package com.exemplo.agendamento.domain;

import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentoLegalTest {

    private static final Instant AGORA = Instant.parse("2030-01-10T12:00:00Z");

    private static DocumentoLegal documento(String versao, String conteudo) {
        return new DocumentoLegal(TipoDocumentoLegal.TERMOS_DE_USO, versao, "Termos fictícios", conteudo,
                AGORA.minusSeconds(3600));
    }

    @Test
    void calculaSha256DoConteudoEmHexadecimalMinusculo() {
        // vetor de teste do FIPS 180-2
        assertThat(DocumentoLegal.sha256("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(documento("1.0", "abc").getHashSha256())
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void hashUsaUtf8EMudaComQualquerAlteracaoDoTexto() {
        String hash = DocumentoLegal.sha256("Política de privacidade fictícia");

        // mesmo valor de: printf '%s' 'Política de privacidade fictícia' | sha256sum
        assertThat(hash).isEqualTo("a84076241c281b8ad6545c5656451ed92fabb079f98457d72143ca487880f50e");
        assertThat(DocumentoLegal.sha256("Politica de privacidade ficticia")).isNotEqualTo(hash);
        assertThat(DocumentoLegal.sha256("Política de privacidade fictícia ")).isNotEqualTo(hash);
    }

    @Test
    void nasceComoRascunho() {
        assertThat(documento("1.0", "texto").situacaoEm(AGORA, null)).isEqualTo(SituacaoDocumentoLegal.RASCUNHO);
    }

    @Test
    void situacaoDependeDaVigenciaEDaVersaoEmVigorDoTipo() {
        DocumentoLegal antiga = documento("1.0", "texto 1");
        antiga.ativar(AGORA.minusSeconds(60));
        DocumentoLegal atual = documento("2.0", "texto 2");
        atual.ativar(AGORA);
        DocumentoLegal futura = documento("3.0", "texto 3");
        futura.ativar(AGORA.plusSeconds(60));

        assertThat(atual.situacaoEm(AGORA, AGORA)).isEqualTo(SituacaoDocumentoLegal.VIGENTE);
        assertThat(antiga.situacaoEm(AGORA, AGORA)).isEqualTo(SituacaoDocumentoLegal.SUBSTITUIDA);
        assertThat(futura.situacaoEm(AGORA, AGORA)).isEqualTo(SituacaoDocumentoLegal.PROGRAMADA);
        // quando a futura chega, a atual passa a ser substituída
        Instant depois = AGORA.plusSeconds(60);
        assertThat(futura.situacaoEm(depois, depois)).isEqualTo(SituacaoDocumentoLegal.VIGENTE);
        assertThat(atual.situacaoEm(depois, depois)).isEqualTo(SituacaoDocumentoLegal.SUBSTITUIDA);
    }

    @Test
    void naoPodeSerAtivadoDuasVezes() {
        DocumentoLegal doc = documento("1.0", "texto");
        doc.ativar(AGORA);

        assertThatThrownBy(() -> doc.ativar(AGORA.plusSeconds(10)))
                .isInstanceOf(ConflitoException.class)
                .hasMessage("A versão 1.0 já foi ativada");
        assertThat(doc.getVigenteDesde()).isEqualTo(AGORA);
    }

    @Test
    void identificacaoTrazTipoEVersao() {
        assertThat(documento("2.0", "texto").identificacao()).isEqualTo("Termos de uso (versão 2.0)");
    }

    @Test
    void aceiteGuardaVersaoHashEDataDoAceite() {
        DocumentoLegal doc = documento("1.0", "texto");
        doc.ativar(AGORA.minusSeconds(10));
        Paciente paciente = paciente();

        AceiteDocumentoLegal aceite = AceiteDocumentoLegal.registrar(paciente, doc, AGORA, AGORA.minusSeconds(10));

        assertThat(aceite.getDocumento()).isSameAs(doc);
        assertThat(aceite.getPaciente()).isSameAs(paciente);
        assertThat(aceite.getHashSha256()).isEqualTo(doc.getHashSha256());
        assertThat(aceite.getAceitoEm()).isEqualTo(AGORA);
    }

    @Test
    void aceitaVersaoProgramada() {
        DocumentoLegal doc = documento("1.0", "texto");
        doc.ativar(AGORA.plusSeconds(3600));

        assertThat(AceiteDocumentoLegal.registrar(paciente(), doc, AGORA, null).getAceitoEm()).isEqualTo(AGORA);
    }

    @Test
    void naoAceitaRascunho() {
        assertThatThrownBy(() -> AceiteDocumentoLegal.registrar(paciente(), documento("1.0", "texto"), AGORA, null))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("Termos de uso (versão 1.0) ainda não foi publicada e não pode ser aceita");
    }

    @Test
    void naoAceitaVersaoSubstituida() {
        DocumentoLegal antiga = documento("1.0", "texto");
        antiga.ativar(AGORA.minusSeconds(60));

        assertThatThrownBy(() -> AceiteDocumentoLegal.registrar(paciente(), antiga, AGORA, AGORA.minusSeconds(1)))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("foi substituída");
    }

    private static Paciente paciente() {
        return new Paciente("Paciente Fictício", "52998224725", "p@exemplo.com", null, LocalDate.of(1990, 1, 1), AGORA);
    }
}
