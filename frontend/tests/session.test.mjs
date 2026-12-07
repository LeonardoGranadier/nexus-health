import test from 'node:test'
import assert from 'node:assert/strict'
import { Sessao, ApiError } from '../src/session.ts'
import { menuDoPerfil, podeAbrir } from '../src/permissoes.ts'

const usuario={id:1,email:'teste@example.com',papel:'ADMIN',pacienteId:null,medicoId:null,ativo:true}
const tokens=(accessToken='a',refreshToken='r')=>({tipo:'Bearer',accessToken,refreshToken,expiraEmSegundos:900,refreshExpiraEmSegundos:604800})
const json=(obj,status=200)=>new Response(JSON.stringify(obj),{status,headers:{'Content-Type':'application/json'}})
const resposta=()=>new Response(null,{status:204})

test('login consulta perfil real e logout limpa a sessão',async()=>{
  const calls=[]
  const s=new Sessao(async(path,init)=>{
    calls.push([path,init])
    if(path.endsWith('/login'))return json(tokens())
    if(path.endsWith('/eu'))return json(usuario)
    return resposta()
  })
  await s.login('teste@example.com','senha-ficticia')
  assert.equal(s.snapshot().usuario.papel,'ADMIN')
  assert.equal(new Headers(calls[1][1].headers).get('Authorization'),'Bearer a')
  await s.logout()
  assert.equal(s.snapshot().usuario,null)
  assert.equal(calls[2][0],'/api/auth/logout')
})
test('duas respostas 401 simultâneas usam uma única renovação',async()=>{
  let renovacoes=0
  const s=new Sessao(async(path,init)=>{
    if(path.endsWith('/login'))return json(tokens())
    if(path.endsWith('/eu'))return json(usuario)
    if(path.endsWith('/renovacao')){
      renovacoes++
      assert.equal(JSON.parse(init.body).refreshToken,'r')
      await new Promise(r=>setTimeout(r,10))
      return json(tokens('b','r2'))
    }
    return new Headers(init.headers).get('Authorization')==='Bearer a'?json({},401):json({ok:true})
  })
  await s.login('teste@example.com','senha')
  assert.deepEqual(await Promise.all([s.api('/api/um'),s.api('/api/dois')]),[{ok:true},{ok:true}])
  assert.equal(renovacoes,1)
})
test('falha na renovação encerra a sessão sem repetir refresh',async()=>{
  let n=0
  const s=new Sessao(async(path)=>{
    if(path.endsWith('/login'))return json(tokens())
    if(path.endsWith('/eu'))return json(usuario)
    if(path.endsWith('/renovacao'))n++
    return json({},401)
  })
  await s.login('teste@example.com','senha')
  await assert.rejects(s.api('/api/consultas'),ApiError)
  assert.equal(s.snapshot().usuario,null)
  assert.equal(n,1)
  await assert.rejects(s.api('/api/consultas'),ApiError)
  assert.equal(n,1)
})
test('403 não renova a sessão',async()=>{
  const s=new Sessao(async(path)=>{
    if(path.endsWith('/login'))return json(tokens())
    if(path.endsWith('/eu'))return json(usuario)
    assert.notEqual(path,'/api/auth/renovacao')
    return json({},403)
  })
  await s.login('teste@example.com','senha')
  await assert.rejects(s.api('/api/consultas'),err=>err.status===403)
  assert.equal(s.snapshot().usuario.id,1)
})
test('menus isolam perfis e módulos pendentes não têm rotas abertas',()=>{
  assert.ok(menuDoPerfil('ADMIN').some(x=>x.id==='usuarios'))
  assert.ok(!menuDoPerfil('PACIENTE').some(x=>x.id==='usuarios'))
  assert.ok(!menuDoPerfil('RECEPCAO').some(x=>x.id==='prontuario'))
  assert.ok(!podeAbrir('ADMIN','financeiro'))
  assert.ok(podeAbrir('PACIENTE','inicio'))
})
