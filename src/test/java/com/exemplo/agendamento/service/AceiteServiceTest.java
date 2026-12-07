package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.AceiteDocumentoLegal;
import com.exemplo.agendamento.domain.DocumentoLegal;
import com.exemplo.agendamento.domain.Paciente;
import com.exemplo.agendamento.domain.TipoDocumentoLegal;
import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.ModalidadeAceite;
import com.exemplo.agendamento.domain.OperacaoAuditoria;
import com.exemplo.agendamento.security.UsuarioLogado;
import com.exemplo.agendamento.dto.AceiteRequest;
import com.exemplo.agendamento.exception.AceitePendenteException;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.repository.AceiteDocumentoLegalRepository;
import com.exemplo.agendamento.repository.DocumentoLegalRepository;
import com.exemplo.agendamento.repository.PacienteRepository;
import com.exemplo.agendamento.repository.TravaDeVigenciaDosDocumentos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AceiteServiceTest {

    private static final Instant AGORA = Instant.parse("2030-01-10T12:00:00Z");
    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final TipoDocumentoLegal TERMOS = TipoDocumentoLegal.TERMOS_DE_USO;

    @Mock
    private AceiteDocumentoLegalRepository aceiteRepository;
    @Mock
    private DocumentoLegalRepository documentoRepository;
    @Mock
    private PacienteRepository pacienteRepository;
    @Mock
    private TravaDeVigenciaDosDocumentos trava;
    @Mock
    private AuditoriaPacienteService auditoria;
    private static final UsuarioLogado ADMIN = new UsuarioLogado(1L, Papel.ADMIN, null, null, null);

    private AceiteService service;
    private Paciente paciente;
    private DocumentoLegal vigente;

    @BeforeEach
    void setUp() {
        service = new AceiteService(aceiteRepository, documentoRepository, pacienteRepository, trava,
                Clock.fixed(AGORA, ZoneOffset.UTC), ZONA, auditoria);
        paciente = new Paciente("Paciente Fictício", "52998224725", "p@exemplo.com", null,
                LocalDate.of(1990, 1, 1), AGORA);
        ReflectionTestUtils.setField(paciente, "id", 1L);
        vigente = new DocumentoLegal(TERMOS, "2.0", "Termos fictícios", "Texto fictício", AGORA.minusSeconds(7200));
        ReflectionTestUtils.setField(vigente, "id", 10L);
        vigente.ativar(AGORA.minusSeconds(3600));
    }

    @Test
    void registraAceiteDaVersaoVigenteTravandoPacienteAntesDaVigencia() {
        when(pacienteRepository.findByIdParaAtualizacao(1L)).thenReturn(Optional.of(paciente));
        when(documentoRepository.findById(10L)).thenReturn(Optional.of(vigente));
        when(aceiteRepository.findByPacienteIdAndDocumentoId(1L, 10L)).thenReturn(Optional.empty());
        when(documentoRepository.findVigenciaAtualDoTipo(TERMOS, AGORA))
                .thenReturn(Optional.of(vigente.getVigenteDesde()));
        when(aceiteRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        AceiteService.Registro registro = service.aceitar(1L, new AceiteRequest(10L), ADMIN);

        assertThat(registro.novo()).isTrue();
        assertThat(registro.aceite().documentoId()).isEqualTo(10L);
        assertThat(registro.aceite().versao()).isEqualTo("2.0");
        assertThat(registro.aceite().hashSha256()).isEqualTo(DocumentoLegal.sha256("Texto fictício"));
        assertThat(registro.aceite().aceitoEm().toInstant()).isEqualTo(AGORA);
        assertThat(registro.aceite().modalidade()).isEqualTo(ModalidadeAceite.ASSISTIDO);
        assertThat(registro.aceite().registradoPor().usuarioId()).isEqualTo(ADMIN.id());
        verify(auditoria).registrar(1L, ADMIN, OperacaoAuditoria.ACEITE, null);
        InOrder ordem = inOrder(pacienteRepository, trava, aceiteRepository);
        ordem.verify(pacienteRepository).findByIdParaAtualizacao(1L);
        ordem.verify(trava).compartilhada();
        ordem.verify(aceiteRepository).saveAndFlush(any());
    }

    @Test
    void aceiteRepetidoDevolveORegistroOriginal() {
        AceiteDocumentoLegal original = AceiteDocumentoLegal.registrar(paciente, vigente, AGORA.minusSeconds(600),
                vigente.getVigenteDesde());
        when(pacienteRepository.findByIdParaAtualizacao(1L)).thenReturn(Optional.of(paciente));
        when(documentoRepository.findById(10L)).thenReturn(Optional.of(vigente));
        when(aceiteRepository.findByPacienteIdAndDocumentoId(1L, 10L)).thenReturn(Optional.of(original));

        AceiteService.Registro registro = service.aceitar(1L, new AceiteRequest(10L), ADMIN);

        assertThat(registro.novo()).isFalse();
        assertThat(registro.aceite().aceitoEm().toInstant()).isEqualTo(AGORA.minusSeconds(600));
        verify(aceiteRepository, never()).saveAndFlush(any());
    }

    @Test
    void naoAceitaVersaoSubstituida() {
        when(pacienteRepository.findByIdParaAtualizacao(1L)).thenReturn(Optional.of(paciente));
        when(documentoRepository.findById(10L)).thenReturn(Optional.of(vigente));
        when(aceiteRepository.findByPacienteIdAndDocumentoId(1L, 10L)).thenReturn(Optional.empty());
        when(documentoRepository.findVigenciaAtualDoTipo(TERMOS, AGORA)).thenReturn(Optional.of(AGORA.minusSeconds(5)));

        assertThatThrownBy(() -> service.aceitar(1L, new AceiteRequest(10L), ADMIN))
                .isInstanceOf(RegraDeNegocioException.class)
                .hasMessageContaining("substituída");
        verify(aceiteRepository, never()).saveAndFlush(any());
    }

    @Test
    void pacienteOuDocumentoInexistenteRetornam404() {
        when(pacienteRepository.findByIdParaAtualizacao(2L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.aceitar(2L, new AceiteRequest(10L), ADMIN))
                .isInstanceOf(RecursoNaoEncontradoException.class);

        when(pacienteRepository.findByIdParaAtualizacao(1L)).thenReturn(Optional.of(paciente));
        when(documentoRepository.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.aceitar(1L, new AceiteRequest(99L), ADMIN))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    @Test
    void exigeAceiteDasVersoesVigentesPendentes() {
        when(documentoRepository.findPendentesDoPacienteEm(1L, AGORA)).thenReturn(List.of(vigente));

        assertThatThrownBy(() -> service.exigirAceitesVigentes(1L))
                .isInstanceOf(AceitePendenteException.class)
                .hasMessageContaining("Termos de uso (versão 2.0)")
                .satisfies(e -> assertThat(((AceitePendenteException) e).getDocumentosPendentes()).containsExactly(10L));
        InOrder ordem = inOrder(trava, documentoRepository);
        ordem.verify(trava).compartilhada();
        ordem.verify(documentoRepository).findPendentesDoPacienteEm(1L, AGORA);
    }

    @Test
    void liberaQuandoNaoHaPendencias() {
        when(documentoRepository.findPendentesDoPacienteEm(1L, AGORA)).thenReturn(List.of());

        assertThatCode(() -> service.exigirAceitesVigentes(1L)).doesNotThrowAnyException();
    }

    @Test
    void historicoDePacienteInexistenteRetorna404() {
        when(pacienteRepository.existsById(5L)).thenReturn(false);

        assertThatThrownBy(() -> service.historico(5L, ADMIN)).isInstanceOf(RecursoNaoEncontradoException.class);
    }
}
