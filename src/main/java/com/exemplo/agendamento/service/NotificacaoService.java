package com.exemplo.agendamento.service;

import com.exemplo.agendamento.domain.*;
import com.exemplo.agendamento.dto.*;
import com.exemplo.agendamento.exception.RecursoNaoEncontradoException;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.springframework.data.domain.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.time.*;

@Service
public class NotificacaoService {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final ZoneId zona;

    public NotificacaoService(JdbcTemplate jdbc, Clock clock, ZoneId zona) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.zona = zona;
    }

    @Transactional(readOnly = true)
    public Page<NotificacaoResponse> listar(boolean somenteNaoLidas, Pageable pageable, UsuarioLogado usuario) {
        exigirPaciente(usuario);
        Pageable pagina = limitar(pageable);
        String filtro = " from notificacoes n join notificacao_outbox o on o.id = n.id where o.paciente_id = ?"
                + (somenteNaoLidas ? " and n.lida_em is null" : "");
        Long total = jdbc.queryForObject("select count(*)" + filtro, Long.class, usuario.pacienteId());
        var itens = jdbc.query("""
                select n.id,o.consulta_id,o.tipo,o.inicio_consulta,n.entregue_em,n.lida_em
                """ + filtro + " order by n.entregue_em desc,n.id desc limit ? offset ?",
                (rs, i) -> {
                    TipoNotificacao tipo = TipoNotificacao.valueOf(rs.getString(3));
                    return new NotificacaoResponse(rs.getLong(1), rs.getLong(2), tipo, mensagem(tipo),
                            local(rs.getTimestamp(4)), local(rs.getTimestamp(5)), local(rs.getTimestamp(6)));
                }, usuario.pacienteId(), pagina.getPageSize(), pagina.getOffset());
        return new PageImpl<>(itens, pagina, total == null ? 0 : total);
    }

    @Transactional
    public void marcarLida(Long id, UsuarioLogado usuario) {
        exigirPaciente(usuario);
        int linhas = jdbc.update("""
                update notificacoes n set lida_em = coalesce(n.lida_em, greatest(n.entregue_em, ?::timestamptz))
                from notificacao_outbox o where n.id = o.id and n.id = ? and o.paciente_id = ?
                """, Timestamp.from(clock.instant()), id, usuario.pacienteId());
        if (linhas == 0) throw new RecursoNaoEncontradoException("Notificação", id);
    }

    @Transactional(readOnly = true)
    public Page<EnvioNotificacaoResponse> envios(EstadoNotificacao estado, Pageable pageable, UsuarioLogado usuario) {
        if (usuario.papel() != Papel.ADMIN) throw new AccessDeniedException("Apenas administradores");
        Pageable pagina = limitar(pageable);
        String filtro = " from notificacao_outbox where (cast(? as varchar) is null or estado = ?)";
        String valor = estado == null ? null : estado.name();
        Long total = jdbc.queryForObject("select count(*)" + filtro, Long.class, valor, valor);
        var itens = jdbc.query("""
                select id,consulta_id,paciente_id,tipo,estado,tentativas,disponivel_em,processado_em,erro_codigo
                """ + filtro + " order by id desc limit ? offset ?",
                (rs, i) -> new EnvioNotificacaoResponse(rs.getLong(1), rs.getLong(2), rs.getLong(3),
                        TipoNotificacao.valueOf(rs.getString(4)), EstadoNotificacao.valueOf(rs.getString(5)),
                        rs.getInt(6), local(rs.getTimestamp(7)), local(rs.getTimestamp(8)), rs.getString(9)),
                valor, valor, pagina.getPageSize(), pagina.getOffset());
        return new PageImpl<>(itens, pagina, total == null ? 0 : total);
    }

    private static void exigirPaciente(UsuarioLogado usuario) {
        if (!usuario.ehPaciente() || usuario.pacienteId() == null) throw new AccessDeniedException("Apenas pacientes");
    }
    private static Pageable limitar(Pageable p) {
        return PageRequest.of(p.getPageNumber(), Math.min(p.getPageSize(), 100));
    }
    private OffsetDateTime local(Timestamp t) { return t == null ? null : t.toInstant().atZone(zona).toOffsetDateTime(); }
    private static String mensagem(TipoNotificacao tipo) {
        return switch (tipo) {
            case AGENDADA -> "Sua consulta foi agendada.";
            case REAGENDADA -> "Sua consulta foi reagendada.";
            case CANCELADA -> "Sua consulta foi cancelada.";
            case LEMBRETE_24H, LEMBRETE_2H -> "Você tem uma consulta próxima. Consulte sua agenda.";
            case PACIENTE_CHAMADO -> "Você foi chamado para atendimento.";
        };
    }
}
