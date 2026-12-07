package com.exemplo.agendamento.domain;

import com.exemplo.agendamento.exception.RegraDeNegocioException;
import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import java.time.Instant;

/** Registro clínico finalizado na inserção. Correções são adendos independentes, nunca UPDATE. */
@Entity
@Immutable
@Table(name = "registros_prontuario")
public class RegistroProntuario {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "atendimento_id", nullable = false)
    private Long atendimentoId;
    @Column(name = "paciente_id", nullable = false)
    private Long pacienteId;
    @Column(name = "medico_id", nullable = false)
    private Long medicoId;
    @Column(name = "autor_id", nullable = false)
    private Long autorId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoRegistroProntuario tipo;
    @Column(name = "registro_original_id")
    private Long registroOriginalId;
    @Column(name = "criado_em", nullable = false)
    private Instant criadoEm;
    @Column(name = "queixa_principal", length = 2000)
    private String queixaPrincipal;
    @Column(columnDefinition = "text")
    private String anamnese;
    @Column(columnDefinition = "text")
    private String alergias;
    @Embedded
    private SinaisVitais sinaisVitais;
    @Column(name = "hipotese_diagnostica", columnDefinition = "text")
    private String hipoteseDiagnostica;
    @Column(columnDefinition = "text")
    private String evolucao;
    @Column(columnDefinition = "text")
    private String prescricao;
    @Column(name = "texto_adendo", columnDefinition = "text")
    private String textoAdendo;

    protected RegistroProntuario() {}

    public static RegistroProntuario evolucao(Atendimento atendimento, Long autorId, Instant agora,
            String queixa, String anamnese, String alergias, SinaisVitais sinaisVitais, String hipotese,
            String evolucao, String prescricao) {
        if (atendimento.getStatus() != StatusAtendimento.EM_ATENDIMENTO) {
            throw new RegraDeNegocioException("Registro clínico exige atendimento em andamento");
        }
        if (evolucao == null || evolucao.isBlank()) {
            throw new RegraDeNegocioException("Evolução clínica obrigatória");
        }
        RegistroProntuario registro = new RegistroProntuario();
        registro.atendimentoId = atendimento.getId();
        registro.pacienteId = atendimento.getConsulta().getPaciente().getId();
        registro.medicoId = atendimento.getMedicoId();
        registro.autorId = autorId;
        registro.tipo = TipoRegistroProntuario.EVOLUCAO;
        registro.criadoEm = agora;
        registro.queixaPrincipal = queixa;
        registro.anamnese = anamnese;
        registro.alergias = alergias;
        registro.sinaisVitais = sinaisVitais;
        registro.hipoteseDiagnostica = hipotese;
        registro.evolucao = evolucao;
        registro.prescricao = prescricao;
        return registro;
    }

    public RegistroProntuario adendo(String texto, Instant agora) {
        if (tipo != TipoRegistroProntuario.EVOLUCAO || id == null || texto == null || texto.isBlank()) {
            throw new RegraDeNegocioException("Adendo exige evolução original e texto");
        }
        RegistroProntuario registro = new RegistroProntuario();
        registro.atendimentoId = atendimentoId;
        registro.pacienteId = pacienteId;
        registro.medicoId = medicoId;
        registro.autorId = autorId;
        registro.tipo = TipoRegistroProntuario.ADENDO;
        registro.registroOriginalId = id;
        registro.criadoEm = agora;
        registro.textoAdendo = texto;
        return registro;
    }

    public Long getId() { return id; }
    public Long getAtendimentoId() { return atendimentoId; }
    public Long getPacienteId() { return pacienteId; }
    public Long getMedicoId() { return medicoId; }
    public Long getAutorId() { return autorId; }
    public TipoRegistroProntuario getTipo() { return tipo; }
    public Long getRegistroOriginalId() { return registroOriginalId; }
    public Instant getCriadoEm() { return criadoEm; }
    public String getQueixaPrincipal() { return queixaPrincipal; }
    public String getAnamnese() { return anamnese; }
    public String getAlergias() { return alergias; }
    public SinaisVitais getSinaisVitais() { return sinaisVitais; }
    public String getHipoteseDiagnostica() { return hipoteseDiagnostica; }
    public String getEvolucao() { return evolucao; }
    public String getPrescricao() { return prescricao; }
    public String getTextoAdendo() { return textoAdendo; }
}
