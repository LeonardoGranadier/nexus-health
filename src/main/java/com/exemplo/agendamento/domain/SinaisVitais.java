package com.exemplo.agendamento.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

/** Valores informados pelo médico; não há interpretação diagnóstica automática. */
@Embeddable
public class SinaisVitais {
    @Column(name = "pressao_sistolica")
    private Integer pressaoSistolica;
    @Column(name = "pressao_diastolica")
    private Integer pressaoDiastolica;
    @Column(name = "frequencia_cardiaca")
    private Integer frequenciaCardiaca;
    @Column(precision = 5, scale = 2)
    private BigDecimal temperatura;
    @Column(precision = 5, scale = 2)
    private BigDecimal peso;
    @Column(precision = 5, scale = 2)
    private BigDecimal altura;

    protected SinaisVitais() {}

    public SinaisVitais(Integer pressaoSistolica, Integer pressaoDiastolica, Integer frequenciaCardiaca,
                        BigDecimal temperatura, BigDecimal peso, BigDecimal altura) {
        this.pressaoSistolica = pressaoSistolica;
        this.pressaoDiastolica = pressaoDiastolica;
        this.frequenciaCardiaca = frequenciaCardiaca;
        this.temperatura = temperatura;
        this.peso = peso;
        this.altura = altura;
    }
    public Integer getPressaoSistolica() { return pressaoSistolica; }
    public Integer getPressaoDiastolica() { return pressaoDiastolica; }
    public Integer getFrequenciaCardiaca() { return frequenciaCardiaca; }
    public BigDecimal getTemperatura() { return temperatura; }
    public BigDecimal getPeso() { return peso; }
    public BigDecimal getAltura() { return altura; }
}
