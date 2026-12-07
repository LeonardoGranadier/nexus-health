export type Papel = 'ADMIN' | 'RECEPCAO' | 'MEDICO' | 'PACIENTE'
export type Usuario = { id: number; email: string; papel: Papel; pacienteId: number | null; medicoId: number | null; ativo: boolean }
type Tokens = { tipo: string; accessToken: string; refreshToken: string; expiraEmSegundos: number; refreshExpiraEmSegundos: number }
export type Estado = { usuario: Usuario | null; motivo?: string }
type Transporte = typeof fetch

export class ApiError extends Error {
  status: number
  retryAfter?: string
  constructor(status: number, message: string, retryAfter?: string) {
    super(message); this.status = status; this.retryAfter = retryAfter
  }
}
const mensagens: Record<number,string> = {
  400: 'Confira os dados informados.', 401: 'E-mail ou senha inválidos, ou sessão expirada.',
  403: 'Você não tem permissão para essa operação.', 404: 'Registro não encontrado.',
  409: 'Não foi possível concluir por causa de um conflito.', 422: 'A operação não atende às regras do sistema.',
  429: 'Muitas tentativas. Aguarde antes de tentar novamente.', 503: 'Serviço temporariamente indisponível.'
}
export class Sessao {
  private tokens: Tokens | null = null
  private expiracao = 0
  private geracao = 0
  private renovando: Promise<void> | null = null
  private estado: Estado = {usuario: null}
  private ouvintes = new Set<() => void>()
  private transporte: Transporte
  constructor(transporte: Transporte = fetch.bind(globalThis)) { this.transporte = transporte }
  snapshot = () => this.estado
  subscribe = (fn: () => void) => { this.ouvintes.add(fn); return () => {this.ouvintes.delete(fn)} }
  private publicar(estado: Estado) { this.estado = estado; this.ouvintes.forEach(fn => fn()) }
  private limpar(motivo?: string) {
    this.geracao++; this.tokens = null; this.expiracao = 0; this.renovando = null
    this.publicar({usuario: null, motivo})
  }
  private guardar(tokens: Tokens) {
    if (tokens.tipo !== 'Bearer' || !tokens.accessToken || !tokens.refreshToken || tokens.expiraEmSegundos <= 0)
      throw new ApiError(500, 'Resposta de autenticação inválida.')
    this.tokens = tokens; this.expiracao = Date.now() + tokens.expiraEmSegundos * 1000
  }
  private async enviar<T>(path: string, init: RequestInit = {}): Promise<T> {
    if (!path.startsWith('/api/') || path.startsWith('//')) throw new Error('Rota de API inválida')
    let response: Response
    try {
      response = await this.transporte(path, {...init, credentials:'same-origin', cache:'no-store',
        redirect:'error', headers: new Headers(init.headers)})
    } catch {
      throw new ApiError(0, 'Não foi possível conectar ao sistema. Verifique se a API está em execução.')
    }
    if (!response.ok) {
      // Não exibe detalhes internos, tokens ou corpos de erro.
      throw new ApiError(response.status, mensagens[response.status] || 'Ocorreu um erro. Tente novamente.',
        response.headers.get('Retry-After') || undefined)
    }
    if (response.status === 204) return undefined as T
    return await response.json() as T
  }
  private post<T>(path: string, body: object) {
    return this.enviar<T>(path,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body)})
  }
  async login(email: string, senha: string) {
    this.limpar()
    const g = this.geracao
    try {
      const tokens = await this.post<Tokens>('/api/auth/login',{email,senha})
      if (g !== this.geracao) throw new ApiError(401,'Sessão interrompida.')
      this.guardar(tokens)
      const usuario = await this.api<Usuario>('/api/auth/eu')
      if (g !== this.geracao) throw new ApiError(401,'Sessão interrompida.')
      if (!usuario.ativo || !['ADMIN','RECEPCAO','MEDICO','PACIENTE'].includes(usuario.papel))
        throw new ApiError(403,'Perfil indisponível.')
      this.publicar({usuario})
    } catch (err) {
      if (g === this.geracao) this.limpar()
      throw err
    }
  }
  private renovar(): Promise<void> {
    if (this.renovando) return this.renovando
    if (!this.tokens) return Promise.reject(new ApiError(401,'Sessão expirada.'))
    const g=this.geracao, refreshToken=this.tokens.refreshToken
    const promessa: Promise<void>=this.post<Tokens>('/api/auth/renovacao',{refreshToken}).then(tokens=>{
      if(g!==this.geracao) throw new ApiError(401,'Sessão interrompida.')
      this.guardar(tokens)
    }).catch(err=>{
      // O refresh é de uso único. Falha ambígua não autoriza uma segunda tentativa.
      if(g===this.geracao) this.limpar('Sua sessão terminou. Entre novamente.')
      throw err
    }).finally(()=>{if(this.renovando===promessa)this.renovando=null})
    this.renovando=promessa
    return promessa
  }
  async api<T>(path: string, init: RequestInit = {}): Promise<T> {
    const g=this.geracao
    if(!this.tokens) throw new ApiError(401,'Sessão expirada.')
    if(Date.now() >= this.expiracao-5000) await this.renovar()
    if(g!==this.geracao||!this.tokens) throw new ApiError(401,'Sessão interrompida.')
    const token=this.tokens.accessToken
    const realizar=(accessToken:string)=>{
      const headers=new Headers(init.headers)
      headers.set('Authorization','Bearer '+accessToken)
      return this.enviar<T>(path,{...init,headers})
    }
    let resultado:T
    try { resultado=await realizar(token) }
    catch(err) {
      if(!(err instanceof ApiError)||err.status!==401||g!==this.geracao) throw err
      if(this.tokens?.accessToken===token) await this.renovar()
      if(g!==this.geracao||!this.tokens) throw new ApiError(401,'Sessão interrompida.')
      try { resultado=await realizar(this.tokens.accessToken) }
      catch(segundo) {
        if(segundo instanceof ApiError&&segundo.status===401&&g===this.geracao)
          this.limpar('Sua sessão terminou. Entre novamente.')
        throw segundo
      }
    }
    if(g!==this.geracao) throw new ApiError(401,'Sessão interrompida.')
    return resultado
  }
  async logout() {
    try { if(this.tokens) await this.api<void>('/api/auth/logout',{method:'POST'}) }
    finally { this.limpar() }
  }
}
