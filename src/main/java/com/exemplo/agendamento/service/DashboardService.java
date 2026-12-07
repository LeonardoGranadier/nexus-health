package com.exemplo.agendamento.service;

import com.exemplo.agendamento.dto.DashboardDto.*;
import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.exception.RegraDeNegocioException;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import java.math.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;

@Service
@Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
public class DashboardService {
    private final JdbcTemplate jdbc;
    private final ZoneId zona;
    public DashboardService(JdbcTemplate jdbc, ZoneId zona) {this.jdbc=jdbc;this.zona=zona;}

    private static void periodo(LocalDate de,LocalDate ate) {
        if(de==null||ate==null||!de.isBefore(ate)||java.time.temporal.ChronoUnit.DAYS.between(de,ate)>366)
            throw new RegraDeNegocioException("Período deve conter de 1 a 366 dias; ate é exclusivo");
    }
    private Timestamp instante(LocalDate d){return Timestamp.from(d.atStartOfDay(zona).toInstant());}
    private record Escopo(String filtro,List<Object> args){}
    private Escopo escopo(UsuarioLogado u,LocalDate de,LocalDate ate){
        periodo(de,ate);
        List<Object> args=new ArrayList<>(List.of(instante(de),instante(ate)));
        String filtro=" where c.inicio>=? and c.inicio<?";
        if(u.ehMedico()){filtro+=" and c.medico_id=?";args.add(Objects.requireNonNull(u.medicoId()));}
        else if(u.ehPaciente()){filtro+=" and c.paciente_id=?";args.add(Objects.requireNonNull(u.pacienteId()));}
        else if(!u.ehEquipe())throw new AccessDeniedException("Perfil sem acesso");
        return new Escopo(filtro,args);
    }
    public Operacional operacional(LocalDate de,LocalDate ate,UsuarioLogado u){
        Escopo e=escopo(u,de,ate);
        Long pacientes=u.ehEquipe()?jdbc.queryForObject("select count(*) from pacientes",Long.class):null;
        Long medicos=u.ehEquipe()?jdbc.queryForObject("select count(*) from medicos",Long.class):null;
        return jdbc.queryForObject("""
            select count(*),
              count(*) filter(where c.status='AGENDADA' and a.id is null),
              count(*) filter(where a.status in ('AGUARDANDO','CHAMADO','EM_ATENDIMENTO')),
              count(*) filter(where a.status='FINALIZADO'),
              count(*) filter(where c.status='CANCELADA' or a.status='CANCELADO'),
              count(*) filter(where a.status='NAO_COMPARECEU'),
              avg(extract(epoch from (a.iniciado_em-a.checkin_em))/60) filter(where a.iniciado_em>=a.checkin_em),
              avg(extract(epoch from (a.encerrado_em-a.iniciado_em))/60)
                filter(where a.status='FINALIZADO' and a.encerrado_em>=a.iniciado_em)
            from consultas c left join atendimentos a on a.consulta_id=c.id
            """+e.filtro(),(rs,n)->{
            long realizadas=rs.getLong(4),ausencias=rs.getLong(6);
            return new Operacional(de,ate,pacientes,medicos,rs.getLong(1),rs.getLong(2),rs.getLong(3),
                    realizadas,rs.getLong(5),ausencias,percentual(ausencias,realizadas+ausencias),
                    arredondar(rs.getBigDecimal(7)),arredondar(rs.getBigDecimal(8)));
        },e.args().toArray());
    }
    public List<Especialidade> especialidades(LocalDate de,LocalDate ate,UsuarioLogado u){
        if(!u.ehEquipe())throw new AccessDeniedException("Apenas equipe");
        Escopo e=escopo(u,de,ate);
        return jdbc.query("""
            select m.especialidade,count(*) from consultas c join medicos m on m.id=c.medico_id
            """+e.filtro()+" and c.status='AGENDADA' group by m.especialidade order by count(*) desc,m.especialidade",
                (rs,n)->new Especialidade(rs.getString(1),rs.getLong(2)),e.args().toArray());
    }
    public Ocupacao ocupacao(LocalDate de,LocalDate ate,UsuarioLogado u){
        periodo(de,ate);
        if(!u.ehEquipe()&&!u.ehMedico())throw new AccessDeniedException("Acesso à ocupação negado");
        String filtro=u.ehMedico()?" and m.id=?":"";
        List<Object> args=new ArrayList<>(List.of(de,ate,zona.getId()));
        if(u.ehMedico())args.add(Objects.requireNonNull(u.medicoId()));
        // Grade atual, descontando intervalos, feriados e bloqueios. Cada intervalo tem 30 minutos.
        return jdbc.queryForObject("""
            with dias as (
              select dia::date data from generate_series(cast(? as date)::timestamp,(cast(? as date)-1)::timestamp,interval '1 day') dia
            ), slots as (
              select m.id medico_id,d.data, (d.data + (g*interval '30 minutes')) local_inicio,
                (d.data + (g*interval '30 minutes')) at time zone ? inicio
              from dias d cross join medicos m
              join horarios_atendimento h on h.medico_id=m.id
              cross join generate_series(0,47) g
              where m.agenda_configurada and h.dia_semana =
                (array['SEGUNDA','TERCA','QUARTA','QUINTA','SEXTA','SABADO','DOMINGO'])[extract(isodow from d.data)::int]
                and (g*interval '30 minutes') >= (h.hora_inicio-time '00:00')
                and ((g+1)*interval '30 minutes') <= (h.hora_fim-time '00:00')
                and not exists(select 1 from feriados f where f.data=d.data)
                and not exists(select 1 from intervalos_atendimento i where i.medico_id=m.id
                    and i.dia_semana=h.dia_semana
                    and (g*interval '30 minutes') < (i.hora_fim-time '00:00')
                    and ((g+1)*interval '30 minutes') > (i.hora_inicio-time '00:00'))
            """+filtro+"""
            ), vagas as (
              select s.* from slots s where not exists(select 1 from bloqueios_agenda b
                where b.medico_id=s.medico_id and b.inicio<s.inicio+interval '30 minutes' and b.fim>s.inicio)
            )
            select count(*),count(*) filter(where exists(select 1 from consultas c
                where c.medico_id=v.medico_id and c.status='AGENDADA'
                  and c.inicio<v.inicio+interval '30 minutes' and c.fim>v.inicio))
            from vagas v
            """,(rs,n)->new Ocupacao(rs.getLong(1),rs.getLong(2),percentual(rs.getLong(2),rs.getLong(1))),args.toArray());
    }
    public Financeiro financeiro(LocalDate de,LocalDate ate,UsuarioLogado u){
        admin(u);periodo(de,ate);
        var serie=jdbc.query("""
            with dias as (select data::date dia from generate_series(cast(? as date)::timestamp,(cast(? as date)-1)::timestamp,interval '1 day') data),
            totais as (
              select (criado_em at time zone ?)::date dia,
              coalesce(sum(valor) filter(where tipo='PAGAMENTO'),0) receitas,
              coalesce(sum(valor) filter(where tipo='ESTORNO'),0) estornos,
              coalesce(sum(valor) filter(where tipo='DESPESA'),0) despesas
              from movimentos_financeiros where criado_em>=? and criado_em<? group by 1
            )
            select d.dia,coalesce(t.receitas,0),coalesce(t.estornos,0),coalesce(t.despesas,0)
            from dias d left join totais t on t.dia=d.dia order by d.dia
            """,(rs,n)->new DiaFinanceiro(rs.getObject(1,LocalDate.class),rs.getBigDecimal(2),rs.getBigDecimal(3),
                rs.getBigDecimal(4),rs.getBigDecimal(2).subtract(rs.getBigDecimal(3)).subtract(rs.getBigDecimal(4))),
                de,ate,zona.getId(),instante(de),instante(ate));
        BigDecimal receitas=serie.stream().map(DiaFinanceiro::receitas).reduce(BigDecimal.ZERO,BigDecimal::add);
        BigDecimal estornos=serie.stream().map(DiaFinanceiro::estornos).reduce(BigDecimal.ZERO,BigDecimal::add);
        BigDecimal despesas=serie.stream().map(DiaFinanceiro::despesas).reduce(BigDecimal.ZERO,BigDecimal::add);
        BigDecimal receber=jdbc.queryForObject("""
            select coalesce(sum(b.valor-coalesce(m.total,0)),0) from cobrancas b
            left join (select cobranca_id,sum(case when tipo in ('PAGAMENTO','DESCONTO') then valor
              when tipo='ESTORNO' then -valor else 0 end) total from movimentos_financeiros
              where cobranca_id is not null group by cobranca_id) m on m.cobranca_id=b.id
            """,BigDecimal.class);
        return new Financeiro(de,ate,receitas,estornos,despesas,receitas.subtract(estornos).subtract(despesas),receber,serie);
    }
    public String csv(LocalDate de,LocalDate ate,UsuarioLogado u){
        Financeiro f=financeiro(de,ate,u);
        StringBuilder s=new StringBuilder("data,receitas,estornos,despesas,saldo\r\n");
        for(var d:f.serieDiaria())s.append(d.data()).append(',').append(d.receitas().toPlainString()).append(',')
                .append(d.estornos().toPlainString()).append(',').append(d.despesas().toPlainString()).append(',')
                .append(d.saldo().toPlainString()).append("\r\n");
        return s.toString();
    }
    private static void admin(UsuarioLogado u){if(u.papel()!=Papel.ADMIN)throw new AccessDeniedException("Apenas ADMIN");}
    static BigDecimal percentual(long parte,long total){
        return total==0?null:BigDecimal.valueOf(parte).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(total),2,RoundingMode.HALF_UP);
    }
    private static BigDecimal arredondar(BigDecimal v){return v==null?null:v.setScale(2,RoundingMode.HALF_UP);}
}
