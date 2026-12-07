import type { Papel } from './session.ts'

export const nomes: Record<Papel,string> = {ADMIN:'Administração', RECEPCAO:'Recepção', MEDICO:'Médico', PACIENTE:'Paciente'}
export type MenuItem = {id: string; titulo: string; papeis: Papel[]; pronto: boolean}
export const menu: MenuItem[] = [
  {id:'inicio',titulo:'Visão geral',papeis:['ADMIN','RECEPCAO','MEDICO','PACIENTE'],pronto:true},
  {id:'agenda',titulo:'Agenda',papeis:['ADMIN','RECEPCAO','MEDICO','PACIENTE'],pronto:false},
  {id:'pacientes',titulo:'Pacientes',papeis:['ADMIN','RECEPCAO'],pronto:false},
  {id:'medicos',titulo:'Médicos',papeis:['ADMIN','RECEPCAO'],pronto:false},
  {id:'fila',titulo:'Fila de atendimento',papeis:['ADMIN','RECEPCAO','MEDICO'],pronto:false},
  {id:'prontuario',titulo:'Prontuário',papeis:['ADMIN','MEDICO','PACIENTE'],pronto:false},
  {id:'financeiro',titulo:'Financeiro',papeis:['ADMIN','RECEPCAO','PACIENTE'],pronto:false},
  {id:'notificacoes',titulo:'Notificações',papeis:['PACIENTE'],pronto:false},
  {id:'documentos',titulo:'Documentos legais',papeis:['ADMIN','PACIENTE'],pronto:false},
  {id:'usuarios',titulo:'Usuários',papeis:['ADMIN'],pronto:false},
  {id:'relatorios',titulo:'Relatórios',papeis:['ADMIN'],pronto:false},
  {id:'configuracoes',titulo:'Configurações',papeis:['ADMIN','RECEPCAO','MEDICO','PACIENTE'],pronto:true}
]
export const menuDoPerfil=(papel:Papel)=>menu.filter(item=>item.papeis.includes(papel))
export const podeAbrir=(papel:Papel,id:string)=>menuDoPerfil(papel).some(item=>item.id===id&&item.pronto)
