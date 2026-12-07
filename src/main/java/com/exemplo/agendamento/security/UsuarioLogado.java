package com.exemplo.agendamento.security;

import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.domain.Responsavel;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;

import java.util.Objects;
import java.util.UUID;

/**
 * Usuário da requisição, montado a partir das claims do access token.
 * <p>
 * Regras de propriedade: ADMIN e RECEPCAO enxergam todos os pacientes e consultas; PACIENTE só os próprios dados e
 * consultas; MEDICO só a própria agenda. Recurso de outra pessoa responde 404 (não revela que existe).
 */
public record UsuarioLogado(Long id, Papel papel, Long pacienteId, Long medicoId, UUID sessaoId) {

    public UsuarioLogado {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(papel, "papel");
    }

    /** Administração e recepção: acesso a todos os pacientes e agendamentos. */
    public boolean ehEquipe() {
        return papel == Papel.ADMIN || papel == Papel.RECEPCAO;
    }

    public boolean ehPaciente() {
        return papel == Papel.PACIENTE;
    }

    public boolean ehMedico() {
        return papel == Papel.MEDICO;
    }

    public boolean podeAcessarPaciente(Long idPaciente) {
        return ehEquipe() || (ehPaciente() && Objects.equals(pacienteId, idPaciente));
    }

    /** Leitura: equipe, o paciente da consulta ou o médico da consulta. */
    public boolean podeAcessarConsulta(Long idMedico, Long idPaciente) {
        return podeAcessarPaciente(idPaciente) || (ehMedico() && Objects.equals(medicoId, idMedico));
    }

    /** Cancelar e reagendar: equipe ou o próprio paciente. O médico só consulta a agenda. */
    public boolean podeAlterarConsulta(Long idPaciente) {
        return podeAcessarPaciente(idPaciente);
    }

    /** Agenda de disponibilidade (horários, intervalos, bloqueios e férias): equipe ou o próprio médico. */
    public boolean podeGerenciarAgendaDoMedico(Long idMedico) {
        return ehEquipe() || (ehMedico() && Objects.equals(medicoId, idMedico));
    }

    /** Check-in na recepção: só a equipe. */
    public boolean podeFazerCheckin() {
        return ehEquipe();
    }

    /** Fila de atendimento (ver, chamar, iniciar, finalizar, cancelar): equipe ou o próprio médico. */
    public boolean podeConduzirFilaDoMedico(Long idMedico) {
        return ehEquipe() || (ehMedico() && Objects.equals(medicoId, idMedico));
    }

    public void exigirAcessoAoPaciente(Long idPaciente) {
        if (!podeAcessarPaciente(idPaciente)) {
            throw new RecursoNaoEncontradoException("Paciente", idPaciente);
        }
    }

    public Responsavel comoResponsavel() {
        return new Responsavel(id, papel);
    }
}
