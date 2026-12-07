package com.exemplo.agendamento.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcType;
import org.hibernate.type.descriptor.jdbc.LocalTimeJdbcType;

import java.time.LocalTime;

/** Intervalo recorrente (almoço ou descanso) dentro do horário de atendimento, em hora local: [inicio, fim). */
@Entity
@Table(name = "intervalos_atendimento")
public class IntervaloAtendimento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "medico_id", nullable = false, updatable = false)
    private Long medicoId;

    @Enumerated(EnumType.STRING)
    @Column(name = "dia_semana", nullable = false, length = 10, updatable = false)
    private DiaDaSemana diaSemana;

    // Hora local pura: gravada com setObject(LocalTime), sem passar por java.sql.Time. O padrão do Hibernate
    // converteria do fuso da JVM para o hibernate.jdbc.time_zone (UTC) e deslocaria a hora numa JVM fora de UTC.
    @JdbcType(LocalTimeJdbcType.class)
    @Column(name = "hora_inicio", nullable = false, updatable = false)
    private LocalTime inicio;

    @JdbcType(LocalTimeJdbcType.class)
    @Column(name = "hora_fim", nullable = false, updatable = false)
    private LocalTime fim;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private TipoIntervalo tipo;

    protected IntervaloAtendimento() {
    }

    public IntervaloAtendimento(Long medicoId, DiaDaSemana diaSemana, LocalTime inicio, LocalTime fim,
                                TipoIntervalo tipo) {
        this.medicoId = medicoId;
        this.diaSemana = diaSemana;
        this.inicio = inicio;
        this.fim = fim;
        this.tipo = tipo;
    }

    public Long getId() { return id; }
    public Long getMedicoId() { return medicoId; }
    public DiaDaSemana getDiaSemana() { return diaSemana; }
    public LocalTime getInicio() { return inicio; }
    public LocalTime getFim() { return fim; }
    public TipoIntervalo getTipo() { return tipo; }
}
