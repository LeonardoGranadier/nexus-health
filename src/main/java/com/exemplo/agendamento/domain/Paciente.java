package com.exemplo.agendamento.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

@Entity
@Table(name = "pacientes")
public class Paciente {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String nome;

    @Column(nullable = false, length = 11, unique = true)
    private String cpf;

    @Column(nullable = false, length = 120, unique = true)
    private String email;

    @Column(length = 11)
    private String telefone;

    @Column(name = "data_nascimento", nullable = false)
    private LocalDate dataNascimento;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private Instant criadoEm;

    protected Paciente() {
    }

    public Paciente(String nome, String cpf, String email, String telefone, LocalDate dataNascimento, Instant criadoEm) {
        this.nome = nome;
        this.cpf = cpf;
        this.email = email;
        this.telefone = telefone;
        this.dataNascimento = dataNascimento;
        this.criadoEm = criadoEm;
    }

    /** CPF e id são preservados; devolve somente os nomes dos campos efetivamente alterados. */
    public Set<CampoPaciente> atualizar(String nome, String email, String telefone, LocalDate dataNascimento) {
        var alterados = EnumSet.noneOf(CampoPaciente.class);
        if (!Objects.equals(this.nome, nome)) alterados.add(CampoPaciente.NOME);
        if (!Objects.equals(this.email, email)) alterados.add(CampoPaciente.EMAIL);
        if (!Objects.equals(this.telefone, telefone)) alterados.add(CampoPaciente.TELEFONE);
        if (!Objects.equals(this.dataNascimento, dataNascimento)) alterados.add(CampoPaciente.DATA_NASCIMENTO);
        this.nome = nome;
        this.email = email;
        this.telefone = telefone;
        this.dataNascimento = dataNascimento;
        return alterados;
    }

    public Long getId() { return id; }
    public String getNome() { return nome; }
    public String getCpf() { return cpf; }
    public String getEmail() { return email; }
    public String getTelefone() { return telefone; }
    public LocalDate getDataNascimento() { return dataNascimento; }
    public Instant getCriadoEm() { return criadoEm; }
}
