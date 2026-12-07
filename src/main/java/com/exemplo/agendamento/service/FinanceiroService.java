package com.exemplo.agendamento.service;

import com.exemplo.agendamento.dto.FinanceiroDto.*;
import com.exemplo.agendamento.domain.Papel;
import com.exemplo.agendamento.exception.*;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;

@Service
@Transactional
public class FinanceiroService {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final ZoneId zona;
    public FinanceiroService(JdbcTemplate jdbc, Clock clock, ZoneId zona) {
        this.jdbc = jdbc; this.clock = clock; this.zona = zona;
    }

    public Procedimento criarProcedimento(ProcedimentoRequest r, UsuarioLogado u) {
        admin(u);
        Long id = jdbc.queryForObject("""
                insert into procedimentos_financeiros(nome,preco,criado_por,criado_em) values (?,?,?,?) returning id
                """, Long.class, r.nome().trim(), r.preco(), u.id(), agora());
        return new Procedimento(id, r.nome().trim(), r.preco());
    }

    public List<Procedimento> procedimentos(UsuarioLogado u) {
        equipe(u);
        return jdbc.query("select id,nome,preco from procedimentos_financeiros order by id",
                (rs,n) -> new Procedimento(rs.getLong(1),rs.getString(2),rs.getBigDecimal(3)));
    }

    public Cobranca gerar(CobrancaRequest r, UsuarioLogado u) {
        equipe(u);
        var consulta = jdbc.query("select status from consultas where id = ? for update",
                (rs,n)->rs.getString(1), r.consultaId());
        if (consulta.isEmpty()) throw new RecursoNaoEncontradoException("Consulta",r.consultaId());
        if (!"AGENDADA".equals(consulta.getFirst())) throw new RegraDeNegocioException("Consulta cancelada");
        var precos = jdbc.query("select preco from procedimentos_financeiros where id = ?",
                (rs,n)->rs.getBigDecimal(1),r.procedimentoId());
        if (precos.isEmpty()) throw new RecursoNaoEncontradoException("Procedimento",r.procedimentoId());
        var ids = jdbc.query("""
                insert into cobrancas(consulta_id,procedimento_id,valor,criado_por,criado_em)
                values (?,?,?,?,?) on conflict (consulta_id) do nothing returning id
                """,(rs,n)->rs.getLong(1),r.consultaId(),r.procedimentoId(),precos.getFirst(),u.id(),agora());
        if (ids.isEmpty()) throw new ConflitoException("Consulta já possui cobrança");
        return buscar(ids.getFirst(),u);
    }

    private static final String COBRANCAS = """
            select b.id,b.consulta_id,c.paciente_id,b.procedimento_id,b.valor,
            coalesce((select sum(m.valor) from movimentos_financeiros m where m.cobranca_id=b.id and m.tipo='DESCONTO'),0),
            coalesce((select sum(case when m.tipo='PAGAMENTO' then m.valor when m.tipo='ESTORNO' then -m.valor else 0 end)
                from movimentos_financeiros m where m.cobranca_id=b.id),0)
            from cobrancas b join consultas c on c.id=b.consulta_id
            """;
    private Cobranca mapear(java.sql.ResultSet rs) throws java.sql.SQLException {
        BigDecimal valor=rs.getBigDecimal(5), descontos=rs.getBigDecimal(6), pagos=rs.getBigDecimal(7);
        BigDecimal saldo=valor.subtract(descontos).subtract(pagos);
        String status=statusCobranca(saldo,pagos);
        return new Cobranca(rs.getLong(1),rs.getLong(2),rs.getLong(3),rs.getLong(4),valor,descontos,pagos,saldo,status);
    }
    static String statusCobranca(BigDecimal saldo,BigDecimal pagos) {
        return saldo.signum()==0?"QUITADA":pagos.signum()>0?"PARCIAL":"PENDENTE";
    }
    public Cobranca buscar(Long id, UsuarioLogado u) {
        leitor(u);
        var lista=jdbc.query(COBRANCAS+" where b.id=?",(rs,n)->mapear(rs),id);
        if(lista.isEmpty() || (u.ehPaciente() && !Objects.equals(lista.getFirst().pacienteId(),u.pacienteId())))
            throw new RecursoNaoEncontradoException("Cobrança",id);
        return lista.getFirst();
    }
    public List<Cobranca> listar(UsuarioLogado u, long apos, int limite) {
        leitor(u); int tamanho=Math.max(1,Math.min(limite,100));
        if(u.ehPaciente()) return jdbc.query(COBRANCAS+" where b.id>? and c.paciente_id=? order by b.id limit ?",
                (rs,n)->mapear(rs),apos,u.pacienteId(),tamanho);
        return jdbc.query(COBRANCAS+" where b.id>? order by b.id limit ?",(rs,n)->mapear(rs),apos,tamanho);
    }
    private Cobranca travar(Long id, UsuarioLogado u) {
        var ids=jdbc.query("select id from cobrancas where id=? for update",(rs,n)->rs.getLong(1),id);
        if(ids.isEmpty()) throw new RecursoNaoEncontradoException("Cobrança",id);
        return buscar(id,u);
    }

    public Movimento pagar(Long id, PagamentoRequest r, UsuarioLogado u) {
        equipe(u); travarChave(r.chave()); Cobranca c=travar(id,u);
        var anterior=repetido(r.chave(),id,"PAGAMENTO",r.metodo().name(),r.valor(),null,null);
        if(anterior!=null) return anterior;
        if(r.valor().compareTo(c.saldo())>0) throw new RegraDeNegocioException("Pagamento supera saldo da cobrança");
        Long caixa=caixaPara(r.metodo().name(),false,r.valor());
        return inserir(id,caixa,"PAGAMENTO",r.metodo().name(),r.valor(),null,r.chave(),null,u);
    }
    public Movimento descontar(Long id, AjusteRequest r, UsuarioLogado u) {
        admin(u); travarChave(r.chave()); Cobranca c=travar(id,u);
        var anterior=repetido(r.chave(),id,"DESCONTO",null,r.valor(),null,r.motivo().trim());
        if(anterior!=null) return anterior;
        if(r.valor().compareTo(c.saldo())>0) throw new RegraDeNegocioException("Desconto supera saldo da cobrança");
        return inserir(id,null,"DESCONTO",null,r.valor(),null,r.chave(),r.motivo().trim(),u);
    }
    public Movimento estornar(Long id, Long pagamento, AjusteRequest r, UsuarioLogado u) {
        admin(u); travarChave(r.chave()); travar(id,u);
        var orig=jdbc.query("select * from movimentos_financeiros where id=? and cobranca_id=? and tipo='PAGAMENTO'",
                (rs,n)->movimento(rs),pagamento,id);
        if(orig.isEmpty()) throw new RecursoNaoEncontradoException("Pagamento",pagamento);
        Movimento original=orig.getFirst();
        var anterior=repetido(r.chave(),id,"ESTORNO",original.metodo(),r.valor(),pagamento,r.motivo().trim());
        if(anterior!=null) return anterior;
        BigDecimal total=jdbc.queryForObject("select coalesce(sum(valor),0) from movimentos_financeiros where pagamento_id=? and tipo='ESTORNO'",
                BigDecimal.class,pagamento);
        if(total.add(r.valor()).compareTo(original.valor())>0) throw new RegraDeNegocioException("Estorno supera pagamento");
        Long caixa=caixaPara(original.metodo(),true,r.valor());
        return inserir(id,caixa,"ESTORNO",original.metodo(),r.valor(),pagamento,r.chave(),r.motivo().trim(),u);
    }
    public Movimento despesa(DespesaRequest r, UsuarioLogado u) {
        admin(u); travarChave(r.chave());
        var anterior=repetido(r.chave(),null,"DESPESA",r.metodo().name(),r.valor(),null,r.motivo().trim());
        if(anterior!=null) return anterior;
        Long caixa=caixaPara(r.metodo().name(),true,r.valor());
        return inserir(null,caixa,"DESPESA",r.metodo().name(),r.valor(),null,r.chave(),r.motivo().trim(),u);
    }
    private Movimento repetido(UUID chave,Long cobranca,String tipo,String metodo,BigDecimal valor,Long pagamento,String motivo) {
        var lista=jdbc.query("select * from movimentos_financeiros where chave=?",(rs,n)->movimento(rs),chave);
        if(lista.isEmpty()) return null;
        Movimento m=lista.getFirst();
        if(!Objects.equals(m.cobrancaId(),cobranca)||!m.tipo().equals(tipo)||!Objects.equals(m.metodo(),metodo)
                ||m.valor().compareTo(valor)!=0||!Objects.equals(m.pagamentoId(),pagamento)||!Objects.equals(m.motivo(),motivo))
            throw new ConflitoException("Chave de idempotência já utilizada com outros dados");
        return m;
    }
    private void travarChave(UUID chave) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))",(rs,n)->1,chave.toString());
    }
    private Movimento inserir(Long cobranca,Long caixa,String tipo,String metodo,BigDecimal valor,Long pagamento,
                               UUID chave,String motivo,UsuarioLogado u) {
        var lista=jdbc.query("""
                insert into movimentos_financeiros(cobranca_id,caixa_id,tipo,metodo,valor,pagamento_id,chave,motivo,autor_id,criado_em)
                values (?,?,?,?,?,?,?,?,?,?) on conflict (chave) do nothing returning *
                """,(rs,n)->movimento(rs),cobranca,caixa,tipo,metodo,valor,pagamento,chave,motivo,u.id(),agora());
        return lista.isEmpty()?repetido(chave,cobranca,tipo,metodo,valor,pagamento,motivo):lista.getFirst();
    }
    private Movimento movimento(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Movimento(rs.getLong("id"),rs.getObject("cobranca_id",Long.class),rs.getObject("caixa_id",Long.class),
                rs.getString("tipo"),rs.getString("metodo"),rs.getBigDecimal("valor"),rs.getObject("pagamento_id",Long.class),
                rs.getObject("chave",UUID.class),rs.getString("motivo"),rs.getLong("autor_id"),local(rs.getTimestamp("criado_em")));
    }
    public List<Movimento> movimentos(Long id,UsuarioLogado u) {
        equipe(u); buscar(id,u);
        return jdbc.query("select * from movimentos_financeiros where cobranca_id=? order by id",(rs,n)->movimento(rs),id);
    }
    public Caixa abrir(CaixaRequest r,UsuarioLogado u) {
        admin(u);
        var ids=jdbc.query("""
                insert into caixas_financeiros(saldo_inicial,aberto_por,aberto_em) values (?,?,?)
                on conflict do nothing returning id
                """,(rs,n)->rs.getLong(1),r.saldoInicial(),u.id(),agora());
        if(ids.isEmpty()) throw new ConflitoException("Já existe caixa aberto");
        return caixa(ids.getFirst());
    }
    private Long caixaPara(String metodo,boolean saida,BigDecimal valor) {
        if(!"DINHEIRO".equals(metodo)) return null;
        var ids=jdbc.query("select id from caixas_financeiros where fechado_em is null for update",(rs,n)->rs.getLong(1));
        if(ids.isEmpty()) throw new RegraDeNegocioException("É necessário caixa aberto para dinheiro");
        Long id=ids.getFirst();
        if(saida && caixa(id).saldo().compareTo(valor)<0) throw new RegraDeNegocioException("Saldo de caixa insuficiente");
        return id;
    }
    private Caixa caixa(Long id) {
        var lista=jdbc.query("""
                select x.*,coalesce(x.saldo_final,x.saldo_inicial+coalesce((select sum(case when m.tipo='PAGAMENTO'
                then m.valor else -m.valor end) from movimentos_financeiros m where m.caixa_id=x.id),0)) saldo
                from caixas_financeiros x where x.id=?
                """,(rs,n)->new Caixa(rs.getLong("id"),rs.getBigDecimal("saldo_inicial"),rs.getBigDecimal("saldo"),
                local(rs.getTimestamp("aberto_em")),local(rs.getTimestamp("fechado_em")),rs.getLong("aberto_por"),
                rs.getObject("fechado_por",Long.class)),id);
        if(lista.isEmpty()) throw new RecursoNaoEncontradoException("Caixa",id);
        return lista.getFirst();
    }
    public Caixa consultarCaixa(Long id,UsuarioLogado u) {admin(u);return caixa(id);}
    public Caixa fechar(Long id,UsuarioLogado u) {
        admin(u);
        var ids=jdbc.query("select id from caixas_financeiros where id=? for update",(rs,n)->rs.getLong(1),id);
        if(ids.isEmpty()) throw new RecursoNaoEncontradoException("Caixa",id);
        Caixa c=caixa(id);
        if(c.fechadoEm()!=null) throw new ConflitoException("Caixa já fechado");
        jdbc.update("update caixas_financeiros set fechado_em=?,fechado_por=?,saldo_final=? where id=?",agora(),u.id(),c.saldo(),id);
        return caixa(id);
    }
    public Relatorio relatorio(OffsetDateTime de,OffsetDateTime ate,UsuarioLogado u) {
        admin(u);
        if(!de.isBefore(ate)) throw new RegraDeNegocioException("Intervalo inválido");
        return jdbc.queryForObject("""
                select coalesce(sum(valor) filter(where tipo='PAGAMENTO'),0),
                       coalesce(sum(valor) filter(where tipo='ESTORNO'),0),
                       coalesce(sum(valor) filter(where tipo='DESPESA'),0)
                from movimentos_financeiros where criado_em>=? and criado_em<?
                """,(rs,n)->new Relatorio(rs.getBigDecimal(1),rs.getBigDecimal(2),rs.getBigDecimal(3),
                rs.getBigDecimal(1).subtract(rs.getBigDecimal(2)).subtract(rs.getBigDecimal(3))),
                Timestamp.from(de.toInstant()),Timestamp.from(ate.toInstant()));
    }
    private Timestamp agora(){return Timestamp.from(clock.instant());}
    private OffsetDateTime local(Timestamp t){return t==null?null:t.toInstant().atZone(zona).toOffsetDateTime();}
    private static void admin(UsuarioLogado u){if(u.papel()!=Papel.ADMIN)throw new AccessDeniedException("Apenas ADMIN");}
    private static void equipe(UsuarioLogado u){if(!u.ehEquipe())throw new AccessDeniedException("Apenas equipe");}
    private static void leitor(UsuarioLogado u){if(!u.ehEquipe()&&!u.ehPaciente())throw new AccessDeniedException("Acesso financeiro negado");}
}
