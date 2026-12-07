import { StrictMode, useState, useSyncExternalStore, useEffect, type FormEvent } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter, Routes, Route, Navigate, NavLink, Outlet, useParams, useNavigate } from 'react-router-dom'
import { Activity, ArrowRight, Bell, CalendarDays, ChevronDown, ClipboardList, CreditCard, Eye, EyeOff,
  FileText, HeartPulse, LayoutDashboard, LockKeyhole, LogOut, Mail, Menu, Moon, Settings, ShieldCheck,
  Stethoscope, Sun, Users, X, CircleHelp, Clock, CheckCircle2 } from 'lucide-react'
import { Sessao, ApiError } from './session.ts'
import { menuDoPerfil, nomes, podeAbrir } from './permissoes.ts'
import './styles.css'

const sessao = new Sessao()
const useSessao=()=>useSyncExternalStore(sessao.subscribe,sessao.snapshot)
const icons={inicio:LayoutDashboard,agenda:CalendarDays,pacientes:Users,medicos:Stethoscope,fila:ClipboardList,
  prontuario:HeartPulse,financeiro:CreditCard,notificacoes:Bell,documentos:FileText,usuarios:Users,relatorios:Activity,configuracoes:Settings}
function useTema(){
  const [escuro,setEscuro]=useState(()=>localStorage.getItem('nexus-tema')==='escuro')
  useEffect(()=>{document.documentElement.dataset.tema=escuro?'escuro':'claro';localStorage.setItem('nexus-tema',escuro?'escuro':'claro')},[escuro])
  return {escuro,alternar:()=>setEscuro(v=>!v)}
}
function Marca({escuro=false}:{escuro?:boolean}){
  return <img className="marca" src={escuro?'/logo-escuro.svg':'/logo-colorido.svg'} alt="Nexus Health"/>
}
function Login(){
  const {usuario,motivo}=useSessao()
  const [email,setEmail]=useState(''),[senha,setSenha]=useState(''),[mostrar,setMostrar]=useState(false)
  const [ocupado,setOcupado]=useState(false),[erro,setErro]=useState<string|null>(null)
  const navigate=useNavigate()
  if(usuario)return <Navigate to="/inicio" replace/>
  async function entrar(e:FormEvent<HTMLFormElement>){
    e.preventDefault();if(ocupado)return
    setOcupado(true);setErro(null)
    try{await sessao.login(email.trim(),senha);setSenha('');navigate('/inicio',{replace:true})}
    catch(ex){setErro(ex instanceof ApiError?ex.message+(ex.retryAfter?' Tente em '+ex.retryAfter+' segundos.':''):'Não foi possível entrar.')}
    finally{setOcupado(false)}
  }
  return <main className="login">
    <section className="login-form">
      <div className="login-inner">
        <Marca/>
        <div className="eyebrow"><span className="status-dot"/> PLATAFORMA DE GESTÃO CLÍNICA</div>
        <h1>Bem-vindo ao<br/>Nexus Health<span>.</span></h1>
        <p className="muted login-subtitle">Entre na sua conta para acessar sua área de trabalho.</p>
        <form onSubmit={entrar} aria-label="Login">
          <label htmlFor="email">E-mail</label><div className="input-wrap"><Mail size={19}/><input id="email" autoComplete="username" type="email" required maxLength={120} placeholder="nome@exemplo.com" value={email} onChange={e=>setEmail(e.target.value)}/></div>
          <label htmlFor="senha">Senha</label><div className="input-wrap"><LockKeyhole size={19}/><input id="senha" autoComplete="current-password" type={mostrar?'text':'password'} required maxLength={72} placeholder="Digite sua senha" value={senha} onChange={e=>setSenha(e.target.value)}/><button className="icon-button" type="button" aria-label={mostrar?'Ocultar senha':'Mostrar senha'} onClick={()=>setMostrar(v=>!v)}>{mostrar?<EyeOff size={19}/>:<Eye size={19}/>}</button></div>
          {(erro||motivo)&&<div className="alert" role="alert">{erro||motivo}</div>}
          <button className="primary login-button" disabled={ocupado} type="submit">{ocupado?'Entrando…':'Entrar'}<ArrowRight size={18}/></button>
        </form>
        <p className="help"><CircleHelp size={16}/> Precisa de acesso? Entre em contato com a administração.</p>
        <span className="safe"><ShieldCheck size={18}/> Sessão protegida · Nexus Health</span>
      </div>
    </section>
    <aside className="login-visual" aria-label="Conheça o Nexus Health">
      <div className="visual-copy"><span className="visual-tag"><HeartPulse size={16}/> NEXUS HEALTH</span><h2>Cuidado conectado.<br/>Gestão inteligente.</h2><p>Pacientes, médicos e clínicas em um único lugar.</p></div>
      <div className="orbit orbit-a"/><div className="orbit orbit-b"/>
      <div className="visual-card">
        <div className="visual-card-head"><div className="blue-icon"><CalendarDays size={23}/></div><div><strong>Agenda de consultas</strong><small>Organização em cada atendimento</small></div><span className="tag">Ilustração</span></div>
        {['Agenda e disponibilidade','Fila de atendimento','Prontuário eletrônico'].map((s,i)=><div className="preview-row" key={s}><div className={i===1?'teal-icon':'blue-icon'}>{i===0?<CalendarDays size={20}/>:i===1?<Users size={20}/>:<ClipboardList size={20}/>}</div><span>{s}</span><CheckCircle2 size={18}/></div>)}
        <div className="visual-card-footer"><Clock size={16}/> Tudo integrado em uma plataforma</div>
      </div>
      <div className="security-card"><div className="teal-icon"><ShieldCheck size={28}/></div><div><strong>Controle de acesso</strong><small>Permissões específicas para cada perfil.</small></div></div>
      <span className="visual-footer">GESTÃO CLÍNICA · PLATAFORMA INTEGRADA</span>
    </aside>
  </main>
}
function Layout({tema}:{tema:ReturnType<typeof useTema>}){
  const {usuario}=useSessao()
  const [aberto,setAberto]=useState(false),[saindo,setSaindo]=useState(false)
  const navigate=useNavigate()
  if(!usuario)return <Navigate to="/login" replace/>
  const perfil=usuario.papel
  async function sair(){
    setSaindo(true)
    try{await sessao.logout()}catch{ /* sessão local sempre encerrada */ }
    finally{navigate('/login',{replace:true});setSaindo(false)}
  }
  return <div className="app-shell">
    {aberto&&<button className="overlay" aria-label="Fechar menu" onClick={()=>setAberto(false)}/>}
    <aside className={'sidebar '+(aberto?'mobile-open':'')}>
      <div className="sidebar-top"><Marca escuro={tema.escuro}/><button className="icon-button mobile-close" onClick={()=>setAberto(false)} aria-label="Fechar menu"><X/></button></div>
      <div className="workspace"><div className="workspace-icon"><HeartPulse size={23}/></div><div><strong>Nexus Health</strong><small>{nomes[perfil]}</small></div><ChevronDown size={17}/></div>
      <p className="menu-caption">NAVEGAÇÃO</p>
      <nav aria-label="Menu principal">{menuDoPerfil(perfil).map(item=>{
        const Icon=icons[item.id as keyof typeof icons]
        return item.pronto?<NavLink end key={item.id} to={'/'+item.id} onClick={()=>setAberto(false)} className={({isActive})=>'nav-item '+(isActive?'active':'')}><Icon size={19}/><span>{item.titulo}</span></NavLink>:
          <div className="nav-item disabled" key={item.id} title="Disponível em próxima etapa"><Icon size={19}/><span>{item.titulo}</span><small>Em breve</small></div>
      })}</nav>
      <div className="sidebar-bottom"><div className="sidebar-note"><ShieldCheck size={17}/><span>Ambiente com acesso por perfil</span></div><button className="nav-item logout" onClick={sair} disabled={saindo}><LogOut size={19}/>{saindo?'Saindo…':'Sair da conta'}</button></div>
    </aside>
    <div className="main-area"><header className="topbar"><div className="topbar-left"><button className="icon-button mobile-toggle" onClick={()=>setAberto(true)} aria-label="Abrir menu"><Menu/></button><span className="breadcrumbs">Nexus Health <span>/</span> Área de trabalho</span></div><div className="topbar-right"><button className="icon-button theme-button" aria-label={tema.escuro?'Ativar tema claro':'Ativar tema escuro'} onClick={tema.alternar}>{tema.escuro?<Sun size={21}/>:<Moon size={21}/>}</button><div className="avatar">{usuario.email.slice(0,1).toUpperCase()}</div><div className="profile"><strong>{nomes[perfil]}</strong><small>{usuario.email}</small></div></div></header>
      <main className="content"><Outlet/></main>
    </div>
  </div>
}
function Inicio(){
  const {usuario}=useSessao()
  if(!usuario)return null
  const modulos=menuDoPerfil(usuario.papel).filter(x=>!x.pronto)
  return <>
    <div className="page-heading"><div><span className="eyebrow"><span className="status-dot"/> SESSÃO ATIVA</span><h1>Visão geral</h1><p className="muted">Bem-vindo à sua área de trabalho no Nexus Health.</p></div><span className="role-badge"><ShieldCheck size={17}/> {nomes[usuario.papel]}</span></div>
    <section className="welcome"><div><span className="eyebrow">NEXUS HEALTH · NH-12A</span><h2>Seu cuidado começa aqui.</h2><p>Você está autenticado no sistema. Os módulos serão liberados conforme a integração com a API.</p></div><div className="welcome-symbol"><HeartPulse size={74}/></div></section>
    <section className="section-heading"><h2>Módulos da sua área</h2><p className="muted">Disponibilidade conforme seu perfil de acesso.</p></section>
    <div className="modules">{modulos.map(m=>{const Icon=icons[m.id as keyof typeof icons];return <article className="module-card" key={m.id}><div className="blue-icon"><Icon size={23}/></div><div><strong>{m.titulo}</strong><p>Integração planejada</p></div><span className="pending-badge">Em breve</span></article>})}</div>
    <div className="notice"><ShieldCheck size={20}/><div><strong>Login conectado à API real.</strong><p>Nenhum indicador fictício é exibido. Os dados operacionais serão habilitados nas próximas etapas.</p></div></div>
  </>
}
function Configuracoes({tema}:{tema:ReturnType<typeof useTema>}){
  const {usuario}=useSessao()
  return <><div className="page-heading"><div><h1>Configurações</h1><p className="muted">Preferências locais e informações da conta.</p></div></div>
    <article className="settings-card"><h2>Aparência</h2><p className="muted">Escolha como deseja visualizar o sistema.</p><button className="primary" onClick={tema.alternar}>{tema.escuro?<Sun size={18}/>:<Moon size={18}/>} {tema.escuro?'Ativar tema claro':'Ativar tema escuro'}</button></article>
    <article className="settings-card"><h2>Conta</h2><p>E-mail: <strong>{usuario?.email}</strong></p><p>Perfil: <strong>{usuario&&nomes[usuario.papel]}</strong></p><p className="muted">A alteração de permissões é gerenciada pela administração.</p></article>
  </>
}
function Modulo({tema}:{tema:ReturnType<typeof useTema>}){
  const {id}=useParams(),{usuario}=useSessao()
  if(!usuario||!id||!podeAbrir(usuario.papel,id))return <Navigate to="/inicio" replace/>
  return id==='configuracoes'?<Configuracoes tema={tema}/>:<Inicio/>
}
function App(){
  const tema=useTema()
  return <BrowserRouter><Routes><Route path="/login" element={<Login/>}/><Route element={<Layout tema={tema}/>}><Route path="/:id" element={<Modulo tema={tema}/>}/><Route index element={<Navigate to="/inicio" replace/>}/></Route><Route path="*" element={<Navigate to="/inicio" replace/>}/></Routes></BrowserRouter>
}
createRoot(document.getElementById('root')!).render(<StrictMode><App/></StrictMode>)
