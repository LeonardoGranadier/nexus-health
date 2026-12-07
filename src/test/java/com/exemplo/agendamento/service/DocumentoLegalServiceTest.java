package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.DocumentoLegal;
import com.exemplo.agendamento.domain.SituacaoDocumentoLegal;
import com.exemplo.agendamento.domain.TipoDocumentoLegal;
import com.exemplo.agendamento.dto.AtivarDocumentoLegalRequest;
import com.exemplo.agendamento.dto.DocumentoLegalRequest;
import com.exemplo.agendamento.dto.DocumentoLegalResponse;
import com.exemplo.agendamento.exception.ConflitoException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.DocumentoLegalRepository;
import com.exemplo.agendamento.repository.TravaDeVigenciaDosDocumentos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentoLegalServiceTest {

    private static final Instant AGORA = Instant.parse("2030-01-10T12:00:00Z");
    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final TipoDocumentoLegal TERMOS = TipoDocumentoLegal.TERMOS_DE_USO;

    @Mock
    private DocumentoLegalRepository repository;
    @Mock
    private TravaDeVigenciaDosDocumentos trava;

    private DocumentoLegalService service;

    @BeforeEach
    void setUp() {
        service = new DocumentoLegalService(repository, trava, Clock.fixed(AGORA, ZoneOffset.UTC), ZONA);
    }

    private static DocumentoLegal rascunho(long id, String versao) {
        DocumentoLegal doc = new DocumentoLegal(TERMOS, versao, "Termos fictícios", "Texto fictício " + versao,
                AGORA.minusSeconds(3600));
        ReflectionTestUtils.setField(doc, "id", id);
        return doc;
    }

    @Test
    void cadastraComoRascunhoComHashEConteudoIntacto() {
        when(repository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        String conteudo = "  Texto fictício\ncom quebra de linha  ";

        DocumentoLegalResponse resposta = service.cadastrar(
                new DocumentoLegalRequest(TERMOS, " 1.0 ", " Termos fictícios ", conteudo));

        ArgumentCaptor<DocumentoLegal> captor = ArgumentCaptor.forClass(DocumentoLegal.class);
        verify(repository).saveAndFlush(captor.capture());
        DocumentoLegal salvo = captor.getValue();
        assertThat(salvo.getVersao()).isEqualTo("1.0");
        assertThat(salvo.getTitulo()).isEqualTo("Termos fictícios");
        assertThat(salvo.getConteudo()).isEqualTo(conteudo);
        assertThat(salvo.getHashSha256()).isEqualTo(DocumentoLegal.sha256(conteudo));
        assertThat(salvo.getCriadoEm()).isEqualTo(AGORA);
        assertThat(resposta.situacao()).isEqualTo(SituacaoDocumentoLegal.RASCUNHO);
        assertThat(resposta.vigenteDesde()).isNull();
    }

    @Test
    void rejeitaVersaoRepetidaNoMesmoTipo() {
        when(repository.existsByTipoAndVersao(TERMOS, "1.0")).thenReturn(true);

        assertThatThrownBy(() -> service.cadastrar(new DocumentoLegalRequest(TERMOS, "1.0", "T", "texto")))
                .isInstanceOf(ConflitoException.class);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void rejeitaConteudoRepetidoNoMesmoTipo() {
        when(repository.existsByTipoAndHashSha256(TERMOS, DocumentoLegal.sha256("texto"))).thenReturn(true);

        assertThatThrownBy(() -> service.cadastrar(new DocumentoLegalRequest(TERMOS, "2.0", "T", "texto")))
                .isInstanceOf(ConflitoException.class)
                .hasMessageContaining("mesmo conteúdo");
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void ativaImediatamenteSemCorpoETravaAntesDeLer() {
        DocumentoLegal doc = rascunho(7L, "2.0");
        when(repository.findById(7L)).thenReturn(Optional.of(doc));
        when(repository.findUltimaVigenciaDoTipo(TERMOS)).thenReturn(Optional.of(AGORA.minusSeconds(86400)));
        when(repository.findVigenciaAtualDoTipo(TERMOS, AGORA)).thenReturn(Optional.of(AGORA));

        DocumentoLegalResponse resposta = service.ativar(7L, null);

        assertThat(doc.getVigenteDesde()).isEqualTo(AGORA);
        assertThat(resposta.situacao()).isEqualTo(SituacaoDocumentoLegal.VIGENTE);
        InOrder ordem = inOrder(trava, repository);
        ordem.verify(trava).exclusiva();
        ordem.verify(repository).findById(7L);
        ordem.verify(repository).flush();
    }

    @Test
    void programaVigenciaFutura() {
        DocumentoLegal doc = rascunho(7L, "2.0");
        when(repository.findById(7L)).thenReturn(Optional.of(doc));
        when(repository.findUltimaVigenciaDoTipo(TERMOS)).thenReturn(Optional.empty());
        when(repository.findVigenciaAtualDoTipo(TERMOS, AGORA)).thenReturn(Optional.empty());
        OffsetDateTime amanha = AGORA.plusSeconds(86400).atOffset(ZoneOffset.ofHours(-3));

        DocumentoLegalResponse resposta = service.ativar(7L, new AtivarDocumentoLegalRequest(amanha));

        assertThat(doc.getVigenteDesde()).isEqualTo(amanha.toInstant());
        assertThat(resposta.situacao()).isEqualTo(SituacaoDocumentoLegal.PROGRAMADA);
    }

    @Test
    void rejeitaVigenciaNoPassado() {
        DocumentoLegal doc = rascunho(7L, "2.0");
        when(repository.findById(7L)).thenReturn(Optional.of(doc));

        assertThatThrownBy(() -> service.ativar(7L,
                new AtivarDocumentoLegalRequest(AGORA.minusSeconds(1).atOffset(ZoneOffset.UTC))))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessage("A vigência não pode começar no passado");
        assertThat(doc.getVigenteDesde()).isNull();
    }

    @Test
    void rejeitaVigenciaQueNaoSejaPosteriorAUltimaDoTipo() {
        DocumentoLegal doc = rascunho(7L, "3.0");
        when(repository.findById(7L)).thenReturn(Optional.of(doc));
        // a versão 2.0 já está programada para daqui a uma hora
        when(repository.findUltimaVigenciaDoTipo(TERMOS)).thenReturn(Optional.of(AGORA.plusSeconds(3600)));

        assertThatThrownBy(() -> service.ativar(7L, null))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("posterior à da última versão ativada");
        assertThat(doc.getVigenteDesde()).isNull();
        verify(repository, never()).flush();
    }

    @Test
    void rejeitaAtivarDuasVezes() {
        DocumentoLegal doc = rascunho(7L, "2.0");
        doc.ativar(AGORA.minusSeconds(60));
        when(repository.findById(7L)).thenReturn(Optional.of(doc));

        assertThatThrownBy(() -> service.ativar(7L, null))
                .isInstanceOf(ConflitoException.class)
                .hasMessage("A versão 2.0 já foi ativada");
        assertThat(doc.getVigenteDesde()).isEqualTo(AGORA.minusSeconds(60));
    }

    @Test
    void ativarDocumentoInexistenteRetorna404() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.ativar(99L, null)).isInstanceOf(RecursoNaoEncontradoException.class);
    }
}
