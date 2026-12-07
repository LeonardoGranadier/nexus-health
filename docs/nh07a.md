# NH-07A — Correções defensivas de autenticação

Registro de progresso das correções dos achados A1, A2, M1, M2, M3, B6 e B8 de `docs/revisao-nh07.md`.
Sem commit e sem push. Só dados fictícios e ambiente local.

## Situação

| Item | Achado | Status |
|------|--------|--------|
| Vínculo entre sessão e usuário | A1 | Concluído |
| Permissões pelo estado atual do usuário | A1 | Concluído |
| Rejeição de segredos de exemplo na subida | M1 | Concluído |
| Limite de tentativas de login | A2 | Concluído |
| Política de senhas | A2, B8 | Concluída |
| Expiração máxima da sessão | M3 | Concluída |
| Reuso de refresh token de qualquer geração | M3 | Concluído |
| Credenciais do banco | M2 | Concluído |
| E-mail do admin fora do log | B6 | Concluído |
| Migration `V8__fortalecimento_da_autenticacao.sql` | — | Concluída |
| README | — | Atualizado |
| Testes de regressão | — | Escritos |
| `mvn clean verify` | — | Ver "Resultado da verificação" |

## Correções e onde estão

| Correção | Implementação |
|----------|---------------|
| Token só vale com a sessão do próprio `sub` | `DecodificadorComSessaoAtiva` (substitui `SessaoAtivaValidator`, removido) usa `SessaoRepository.usuarioDaSessaoAtiva(id, usuarioId, agora)`; sessão de outro usuário, revogada, expirada ou de usuário inativo → 401 |
| Papel e vínculos vêm do banco | O mesmo decodificador troca as claims `papel`, `pacienteId` e `medicoId` pelos valores atuais do usuário; mudar o papel vale na próxima requisição |
| Segredo JWT de exemplo ou previsível | `JwtProperties` exige ≥ 32 bytes e recusa os valores de `ValoresDeExemplo` (`.env.exemplo`, "changeme", sequências repetidas etc.) sem exibir o valor |
| Configuração insegura impede a subida | `VerificacaoDeConfiguracaoNaSubida` (BeanFactoryPostProcessor): exige `DB_USERNAME` e `DB_PASSWORD`, recusa senha de banco de exemplo e senha do admin inicial fora da política |
| Limite de tentativas | `LimiteDeTentativasDeLogin` + tabela `tentativas_login`: por e-mail (padrão 5 falhas) e por IP (padrão 50) numa janela de 15 min, bloqueio de 15 min → 429 com `Retry-After`. Chaves gravadas como hash SHA-256; e-mail inexistente também conta, sem guardar o e-mail. Sucesso zera só o contador do e-mail |
| Política de senha | `PoliticaDeSenha` + `@SenhaForte`: 12 a 72 caracteres, no máximo 72 bytes UTF-8 (BCrypt), maiúscula, minúscula e número, sem padrão repetitivo, fora da lista de senhas comuns e de exemplo, sem conter o e-mail. Vale no cadastro (`UsuarioRequest`) e no admin inicial |
| Prazo absoluto da sessão | Coluna `sessoes.expira_absoluta_em` (`criada_em + 30 dias`, configurável em `APP_SESSAO_DURACAO_MAXIMA`); `Sessao.renovar` nunca passa dele; CHECK `ck_sessoes_prazo_absoluto` no banco |
| Reuso de refresh token | Tabela `sessoes_refresh_tokens_usados` guarda o hash de todo refresh já trocado (com backfill do hash anterior); reapresentar qualquer geração revoga a sessão |
| Credenciais do banco | `application.yml` sem valor padrão para `DB_USERNAME`/`DB_PASSWORD`; `docker-compose.yml` exige `DB_PASSWORD` e publica o Postgres só em `127.0.0.1:5432`; `.env.exemplo` sem senhas reais |
| Log do admin inicial | `AdministradorInicial` registra só o id |

## Endpoints

Nenhum endpoint mudou de caminho, método ou formato de resposta. Mudanças de comportamento:

- `POST /api/auth/login` pode responder 429 ("Muitas tentativas", com `Retry-After`).
- `POST /api/usuarios` recusa com 400, no campo `senha`, senhas que antes passavam.
- `POST /api/auth/refresh` revoga a sessão ao receber refresh de qualquer geração anterior e não estende a sessão além do prazo absoluto.

## Decisões

- **Limite por IP desligado na suíte de integração** (`app.seguranca.login.max-falhas-por-ip=0` em `IntegracaoBase`): todo o MockMvc chega de 127.0.0.1 e os testes de falha de login se somariam. O limite por IP tem suíte própria (`LimiteDeTentativasDeLoginIntegrationTest`) com o repositório real.
- **IP do cliente** vem de `getRemoteAddr()`. Atrás de proxy, é preciso configurar `server.forward-headers-strategy` para não bloquear o IP do proxy; nota no README.
- **"postgres" não está na lista de senhas de exemplo do banco**, porque é o usuário padrão e geraria falso positivo no nome de usuário; a senha continua obrigatória e sem default.
- **Volume `pgdata`**: quem já tem o volume criado com a senha antiga precisa usar a mesma senha em `DB_PASSWORD` ou recriar o volume (só ambiente local); nota no README.
- **Senhas antigas de usuários** continuam válidas no login: a política vale para senhas novas. Troca forçada depende do endpoint de troca de senha (M4), fora deste escopo.
- **Sem dependência nova**: o limite usa o Postgres (upsert por JDBC) em vez de Bucket4j, para valer entre instâncias sem infraestrutura extra.

## Testes de regressão

| Suíte | Casos |
|-------|-------|
| `FortalecimentoDaAutenticacaoIntegrationTest` | 10 — sessão de outro usuário, papel forjado, mudança de papel, 429 por e-mail, e-mail inexistente, prazo absoluto (aplicação e CHECK), reuso de duas gerações atrás |
| `LimiteDeTentativasDeLoginIntegrationTest` | 4 — bloqueio por IP, sucesso não zera o IP, janela, limite 0 |
| `PoliticaDeSenhaTest` | 7 (parametrizados) |
| `ValoresDeExemploTest` | 6 |
| `VerificacaoDeConfiguracaoNaSubidaTest` | 5 |
| `DecodificadorComSessaoAtivaTest` | 4 |
| `AdministradorInicialTest` | 3 |
| `UsuarioControllerTest` (novos) | senha fora da política (5 casos) e senha com mais de 72 bytes |

Testes existentes ajustados só onde dependiam do comportamento antigo: senhas fictícias fracas trocadas por fortes,
`AutenticacaoServiceTest`/`AutenticacaoControllerTest` com o novo parâmetro de IP e o limite de tentativas.

## Resultado da verificação

`mvn clean verify` foi iniciado na máquina local, mas a conexão com ela caiu antes do fim e o resultado
**ainda não foi conferido**. Pendente: rodar de novo e registrar aqui o total de testes (base anterior: 590).
