package com.exemplo.agendamento.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "medicos")
public class Medico {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String nome;

    @Column(nullable = false, length = 12, unique = true)
    private String crm;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private Especialidade especialidade;

    @Column(nullable = false, length = 120, unique = true)
    private String email;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private Instant criadoEm;

    /** Liga a regra de disponibilidade: enquanto falso, o médico atende sem restrição de horário (legado). */
    @Column(name = "agenda_configurada", nullable = false)
    private boolean agendaConfigurada;

    protected Medico() {
    }

    public Medico(String nome, String crm, Especialidade especialidade, String email, Instant criadoEm) {
        this.nome = nome;
        this.crm = crm;
        this.especialidade = especialidade;
        this.email = email;
        this.criadoEm = criadoEm;
    }

    /** Definida a agenda semanal, a disponibilidade passa a valer para o médico (não volta atrás). */
    public void configurarAgenda() {
        this.agendaConfigurada = true;
    }

    public Long getId() { return id; }
    public String getNome() { return nome; }
    public String getCrm() { return crm; }
    public Especialidade getEspecialidade() { return especialidade; }
    public String getEmail() { return email; }
    public Instant getCriadoEm() { return criadoEm; }
    public boolean isAgendaConfigurada() { return agendaConfigurada; }
}
