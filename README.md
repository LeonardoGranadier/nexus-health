# API de Agendamento de Consultas Médicas

API REST para cadastro de pacientes e médicos, agendamento, reagendamento, cancelamento e listagem paginada de consultas,
com disponibilidade médica (agenda semanal, intervalos, bloqueios, férias e feriados), aceite obrigatório de documentos
legais versionados (termos de uso e política de privacidade), autenticação JWT e autorização por papel
(ADMIN, MEDICO, RECEPCAO, PACIENTE).

**Stack:** Java 21 · Spring Boot 4.1 · Spring Security (resource server JWT) · Maven · PostgreSQL 17 · Flyway · Docker Compose · JUnit 5 · Mockito · springdoc-openapi (Swagger)

> Todos os dados usados em exemplos e testes são fictícios.

---

## Como executar

Antes de tudo, crie o arquivo `.env` com os segredos (ele está no `.gitignore` e não vai para o git):

```bash
cp .env.exemplo .env
# troque os valores; para o segredo dos tokens e a senha do banco:
openssl rand -base64 48
```

A API **não sobe** sem `APP_JWT_SECRET` (ou com menos de 32 bytes, ou previsível), sem `DB_USERNAME`/`DB_PASSWORD`,
nem com os valores de exemplo do `.env.exemplo` (segredo, senha do banco ou senha do admin): a mensagem de erro cita
só o nome da variável. O `docker compose` também recusa subir sem `DB_PASSWORD`. Na primeira subida, se ainda não houver nenhum ADMIN,
a API cria um com `APP_ADMIN_EMAIL` / `APP_ADMIN_SENHA`; depois disso essas variáveis são ignoradas e podem ser removidas.

### Opção 1 — tudo em Docker (API + banco)

```bash
docker compose up --build
```

- API: http://localhost:8080
- Swagger UI: http://localhost:8080/swagger-ui.html
- OpenAPI (JSON): http://localhost:8080/v3/api-docs
- Health: http://localhost:8080/actuator/health

### Opção 2 — banco em Docker, API local

Pré-requisitos: JDK 21 e Maven 3.9+.

```bash
docker compose up -d postgres
set -a; source .env; set +a     # exporta APP_JWT_SECRET e o admin inicial para a API local
mvn spring-boot:run
```

### Variáveis de ambiente

| Variável       | Padrão                                         | Descrição                               |
|----------------|------------------------------------------------|-----------------------------------------|
| `DB_URL`       | `jdbc:postgresql://localhost:5432/agendamento` | URL JDBC do PostgreSQL                  |
| `DB_USERNAME`  | — (obrigatória; no compose, `agendamento`)     | Usuário do banco                        |
| `DB_PASSWORD`  | — (obrigatória)                                | Senha do banco; valor de exemplo é recusado. Nunca versionar |
| `APP_TIMEZONE` | `America/Sao_Paulo`                            | Fuso usado para exibir datas na resposta e fuso das horas da agenda semanal, das férias e dos feriados |
| `DB_LOCK_TIMEOUT` | `3s`                                        | Espera máxima por um lock de linha (estourou → 409) |
| `DB_STATEMENT_TIMEOUT` | `10s`                                  | Duração máxima de um comando SQL (estourou → 503) |
| `DB_POOL_CONNECTION_TIMEOUT_MS` | `5000`                        | Espera máxima por uma conexão do pool (estourou → 503) |
| `APP_JWT_SECRET` | — (obrigatória)                              | Segredo HMAC (HS256) que assina os access tokens; mínimo 32 bytes. Nunca versionar |
| `APP_JWT_ACCESS_TTL` | `15m`                                    | Validade do access token |
| `APP_JWT_REFRESH_TTL` | `7d`                                    | Validade do refresh token (renovada a cada troca) |
| `APP_SESSAO_DURACAO_MAXIMA` | `30d`                             | Prazo absoluto da sessão, contado do login: depois dele é preciso logar de novo, mesmo renovando |
| `APP_LOGIN_MAX_FALHAS_EMAIL` | `5`                              | Falhas de login do mesmo e-mail na janela até bloquear (0 desliga) |
| `APP_LOGIN_MAX_FALHAS_IP` | `50`                                | Falhas de login do mesmo IP na janela até bloquear (0 desliga) |
| `APP_LOGIN_JANELA` | `15m`                                      | Janela de contagem das falhas |
| `APP_LOGIN_BLOQUEIO` | `15m`                                    | Duração do bloqueio (429 com `Retry-After`) |
| `APP_ADMIN_EMAIL` | — (opcional)                                | E-mail do primeiro ADMIN, criado só se não houver nenhum |
| `APP_ADMIN_SENHA` | — (opcional)                                | Senha do primeiro ADMIN, na mesma política de senha dos usuários (ver "Autenticação e papéis"); gravada só como hash BCrypt |

O banco do compose só escuta em `127.0.0.1:5432`. Quem já tinha o volume `pgdata` de antes continua com a senha antiga
do banco (o PostgreSQL só lê `POSTGRES_PASSWORD` na criação do volume): troque-a com `ALTER USER ... PASSWORD` ou
recrie o volume (`docker compose down -v`, apaga os dados locais).

As migrations do Flyway (`src/main/resources/db/migration`) rodam automaticamente na subida.

---

## Testes

```bash
mvn test        # unitários + integração
mvn verify      # testes + empacotamento do jar
```

Os testes de integração usam um **PostgreSQL real embarcado** ([zonky embedded-postgres](https://github.com/zonkyio/embedded-postgres)):
não é preciso Docker nem banco instalado. As mesmas migrations de produção são aplicadas, então as
exclusion constraints e o comportamento de locks são testados de verdade.

| Suíte                          | Tipo        | O que cobre                                                         |
|--------------------------------|-------------|---------------------------------------------------------------------|
| `ConsultaTest`                 | Unitário    | Duração de 30 min, janela de cancelamento (limite exato de 2h)      |
| `ConsultaServiceTest`          | Unitário (Mockito, relógio fixo) | Passado, conflitos médico/paciente, cancelamento, ordem dos locks |
| `PacienteServiceTest`, `MedicoServiceTest` | Unitário | Duplicidade de CPF/CRM/e-mail, normalização              |
| `ConsultaControllerTest`       | Web (`@WebMvcTest`) | Validação, códigos HTTP, formato de erro, tradução de constraint |
| `CadastroIntegrationTest`      | Integração  | Cadastros, validação, 404, paginação, OpenAPI                       |
| `ConsultaIntegrationTest`      | Integração  | Regras de negócio ponta a ponta, histórico, filtros, constraint no banco |
| `ConcorrenciaIntegrationTest`  | Integração  | 10 requisições simultâneas → exatamente 1 consulta criada           |
| `ConsultaReagendamentoTest`    | Unitário    | Janela de reagendamento (limite exato de 2h), troca de horário e registro do anterior |
| `ReagendamentoServiceTest`     | Unitário (Mockito, relógio fixo) | Prazo, cancelada, passado, mesmo horário, conflitos médico/paciente, ordem dos locks, histórico |
| `ReagendamentoControllerTest`  | Web (`@WebMvcTest`) | Validação, códigos HTTP do reagendamento e do histórico            |
| `ReagendamentoIntegrationTest` | Integração  | Reagendamento ponta a ponta, histórico encadeado, horário liberado, trigger do histórico |
| `ReagendamentoConcorrenciaIntegrationTest` | Integração | Reagendamentos simultâneos para o mesmo horário, na mesma consulta e junto com cancelamento |
| `DocumentoLegalTest`           | Unitário    | SHA-256 (vetor conhecido, UTF-8), situação da versão, ativação única, regras do aceite |
| `DocumentoLegalServiceTest`, `AceiteServiceTest` | Unitário (Mockito, relógio fixo) | Duplicidade, vigência no passado/fora de ordem, idempotência do aceite, bloqueio por aceite pendente, ordem dos locks |
| `DocumentosLegaisControllerTest` | Web (`@WebMvcTest`) | Validação, 201/200 do aceite, 409 de ativação repetida, 422 com `documentosPendentes` |
| `DocumentosLegaisIntegrationTest` | Integração | Nova versão exige novo aceite, consultas existentes preservadas, vigência futura, hash Java = hash do banco, triggers de imutabilidade |
| `DocumentosLegaisConcorrenciaIntegrationTest` | Integração | Aceites simultâneos (1 registro), ativações simultâneas, ativação junto com agendamentos e com aceites |
| `AutenticacaoServiceTest`, `UsuarioServiceTest` | Unitário (Mockito) | Login, mensagem única para credencial inválida, rotação e reuso do refresh, logout, vínculo do usuário, senha só em BCrypt |
| `UsuarioLogadoTest`, `MascaraTest` | Unitário | Matriz de acesso por papel, máscara de CPF/e-mail/telefone |
| `AutorizacaoPorPapelControllerTest`, `AutenticacaoControllerTest`, `UsuarioControllerTest`, `PacienteControllerTest`, `MedicoControllerTest` | Web (`@WebMvcTest` + regras reais do `SecurityConfig`) | 401 sem token/token inválido, 403 por papel, 404 para dado de outra pessoa, máscara no detalhe do médico |
| `AutenticacaoIntegrationTest` | Integração | Login, renovação com rotação, reuso do refresh revoga a sessão, logout e desativação derrubam o token na hora, BCrypt no banco, Swagger com `bearerAuth` |
| `FortalecimentoDaAutenticacaoIntegrationTest`, `LimiteDeTentativasDeLoginIntegrationTest` | Integração | Sessão de outro usuário recusada, papel forjado ou alterado no cadastro, 429 após falhas por e-mail e por IP, janela e fim do bloqueio, prazo absoluto da sessão, reuso de refresh de gerações antigas, constraints da V8 |
| `PoliticaDeSenhaTest`, `ValoresDeExemploTest`, `VerificacaoDeConfiguracaoNaSubidaTest`, `DecodificadorComSessaoAtivaTest`, `AdministradorInicialTest` | Unitário | Política de senha (bytes, classes de caractere, senhas comuns, e-mail), segredos e senhas de exemplo recusados na subida, papel e vínculos vindos do cadastro |
| `AutorizacaoIntegrationTest` | Integração | Paciente e médico só veem o que é seu, recepção gerencia agendamentos, listagens mascaradas, responsável por cancelamento/reagendamento |
| Testes de disponibilidade | Unitário, Web (`@WebMvcTest`) e Integração (PostgreSQL embarcado, incluindo concorrência) | Montagem da agenda semanal, cálculo de disponibilidade e horários livres, bloqueios, férias e feriados, permissões por papel, agendamento/reagendamento fora da disponibilidade, consultas preservadas, exclusion constraints da V6 e alterações de agenda simultâneas a agendamentos |
| `StatusAtendimentoTest`, `AtendimentoTest` | Unitário | Transições permitidas e proibidas (inclusive `AGENDADO`), janela de check-in (limites exatos), consulta cancelada, fluxo completo com histórico, atendimento encerrado, tempo de espera e duração |
| `AtendimentoServiceTest`       | Unitário (Mockito, relógio fixo) | Check-in repetido, fora da janela, 403/404, médico já em atendimento, fila do dia no fuso da aplicação, posições na fila, fila com `AGENDADO`, chamar o próximo (inclusive fila vazia) |
| `AtendimentoControllerTest`    | Web (`@WebMvcTest`) | 201 com `Location`, parâmetros da fila, chamar o próximo, 400/403/404/409/422, tradução das constraints da V7 |
| `AtendimentoIntegrationTest`   | Integração  | Fluxo completo, ordem da fila, fila com consultas `AGENDADO`, chamar o próximo, check-in único e só na janela, um paciente por vez por médico, médico só na própria fila, constraints e triggers do histórico |
| `AtendimentoConcorrenciaIntegrationTest` | Integração | Check-ins simultâneos (1 criado), chamadas concorrentes do mesmo médico (1 aceito), a mesma chamada repetida e chamar o próximo simultâneo (1 aceito) |

Os testes de integração compartilham o banco: `IntegracaoBase.criarPaciente()` já aceita os documentos em vigor,
para que as suítes de agendamento não dependam da ordem em que as suítes de documentos legais rodam.
O segredo JWT e a senha do admin dos testes são gerados aleatoriamente a cada execução; `IntegracaoBase` faz login de
verdade e oferece `autenticadoComo(papel, pacienteId, medicoId)` para montar cenários por papel.

---

## Endpoints

Todas as rotas exigem `Authorization: Bearer <accessToken>`, exceto as marcadas como **público**.

| Método | Caminho                                | Descrição                                  | Acesso |
|--------|----------------------------------------|--------------------------------------------|--------|
| POST   | `/api/auth/login`                      | Login (e-mail e senha) → access + refresh token | público |
| POST   | `/api/auth/renovacao`                  | Troca o refresh token por um par novo (rotação) | público |
| POST   | `/api/auth/logout`                     | Encerra a sessão do token (204)            | autenticado |
| GET    | `/api/auth/eu`                         | Dados do usuário logado                    | autenticado |
| POST   | `/api/usuarios`                        | Cria usuário (papel e vínculo com paciente/médico) | ADMIN |
| GET    | `/api/usuarios/{id}`                   | Busca usuário                              | ADMIN |
| GET    | `/api/usuarios?page=&size=&sort=`      | Lista usuários (e-mail mascarado)          | ADMIN |
| POST   | `/api/usuarios/{id}/desativacao`       | Desativa usuário e derruba as sessões dele | ADMIN |
| POST   | `/api/usuarios/{id}/reativacao`        | Reativa usuário                            | ADMIN |
| POST   | `/api/pacientes`                       | Cadastra paciente                          | ADMIN, RECEPCAO |
| GET    | `/api/pacientes/{id}`                  | Busca paciente (equipe: mascarado)          | ADMIN, RECEPCAO, o próprio PACIENTE |
| POST   | `/api/pacientes/{id}/dados-completos`  | Acesso completo com justificativa auditada | ADMIN, RECEPCAO |
| PUT    | `/api/pacientes/{id}`                  | Atualiza cadastro, sem alterar CPF ou login | ADMIN, RECEPCAO |
| GET    | `/api/pacientes/{id}/auditoria`        | Trilha de auditoria paginada               | ADMIN |
| GET    | `/api/pacientes?page=&size=&sort=`     | Lista pacientes (paginado, mascarado)      | ADMIN, RECEPCAO |
| POST   | `/api/medicos`                         | Cadastra médico                            | ADMIN |
| GET    | `/api/medicos/{id}`                    | Busca médico (e-mail mascarado para quem não é da equipe nem o próprio médico) | autenticado |
| GET    | `/api/medicos?page=&size=&sort=`       | Lista médicos (paginado, e-mail mascarado) | autenticado |
| POST   | `/api/consultas`                       | Agenda consulta (30 min)                   | ADMIN, RECEPCAO, PACIENTE (só para si) |
| POST   | `/api/consultas/{id}/cancelamento`     | Cancela consulta (até 2h antes)            | ADMIN, RECEPCAO, PACIENTE (só as suas) |
| POST   | `/api/consultas/{id}/reagendamento`    | Reagenda consulta (até 2h antes)           | ADMIN, RECEPCAO, PACIENTE (só as suas) |
| GET    | `/api/consultas/{id}/historico-horarios` | Horários anteriores da consulta (reagendamentos) | equipe; paciente e médico da consulta |
| GET    | `/api/consultas/{id}`                  | Busca consulta (inclui canceladas)         | equipe; paciente e médico da consulta |
| GET    | `/api/consultas`                       | Lista consultas paginada com filtros       | equipe; paciente só as suas; médico só a própria agenda |
| POST   | `/api/documentos-legais`               | Cadastra versão de documento legal (rascunho, calcula o SHA-256) | ADMIN |
| POST   | `/api/documentos-legais/{id}/ativacao` | Coloca a versão em vigor (agora ou em `vigenteDesde` futuro) | ADMIN |
| GET    | `/api/documentos-legais/{id}`          | Busca versão (com conteúdo, hash e situação) | autenticado |
| GET    | `/api/documentos-legais?tipo=&page=&size=&sort=` | Lista versões (paginado)          | ADMIN |
| GET    | `/api/documentos-legais/vigentes`      | Versão em vigor de cada tipo               | público |
| POST   | `/api/pacientes/{id}/aceites`          | Registra aceite (201; 200 se já aceitou a mesma versão) | ADMIN, RECEPCAO, o próprio PACIENTE |
| GET    | `/api/pacientes/{id}/aceites`          | Histórico de aceites do paciente           | ADMIN, RECEPCAO, o próprio PACIENTE |
| GET    | `/api/pacientes/{id}/aceites/pendencias` | Versões em vigor que o paciente ainda precisa aceitar | ADMIN, RECEPCAO, o próprio PACIENTE |
| GET    | `/api/medicos/{id}/agenda-semanal`     | Agenda semanal (períodos e intervalos) e consultas fora da disponibilidade | ADMIN, RECEPCAO, o próprio MEDICO |
| PUT    | `/api/medicos/{id}/agenda-semanal`     | Define a agenda semanal inteira (substitui a anterior) e liga a regra de disponibilidade | ADMIN, RECEPCAO, o próprio MEDICO |
| GET    | `/api/medicos/{id}/horarios-disponiveis?de=&ate=` | Horários livres para consulta (até 31 dias) | autenticado |
| POST   | `/api/medicos/{id}/bloqueios`          | Bloqueia um período `[inicio, fim)` da agenda (201) | ADMIN, RECEPCAO, o próprio MEDICO |
| POST   | `/api/medicos/{id}/ferias`             | Registra férias em dias inteiros (201)     | ADMIN, RECEPCAO, o próprio MEDICO |
| GET    | `/api/medicos/{id}/bloqueios?de=&ate=` | Bloqueios e férias que cruzam o período (padrão: de hoje até um ano depois) | ADMIN, RECEPCAO, o próprio MEDICO |
| DELETE | `/api/medicos/{id}/bloqueios/{bloqueioId}` | Remove bloqueio ou férias (204; libera os horários) | ADMIN, RECEPCAO, o próprio MEDICO |
| POST   | `/api/feriados`                        | Cadastra feriado (201, com `consultasAfetadas`) | ADMIN |
| GET    | `/api/feriados?de=&ate=`               | Lista feriados (padrão: de hoje até um ano depois) | autenticado |
| DELETE | `/api/feriados/{id}`                   | Remove feriado (204)                       | ADMIN |
| POST   | `/api/consultas/{id}/check-in`         | Check-in do paciente (201): entra na fila do médico como `AGUARDANDO` | ADMIN, RECEPCAO |
| GET    | `/api/medicos/{id}/fila?data=&incluirEncerrados=&incluirAgendados=` | Fila do médico no dia (padrão: hoje, só ativos), com a posição de quem aguarda, tempo de espera e duração | ADMIN, RECEPCAO, o próprio MEDICO |
| POST   | `/api/medicos/{id}/fila/chamar-proximo?data=` | Chama o primeiro `AGUARDANDO` da fila do dia (422 se ninguém aguarda) | ADMIN, RECEPCAO, o próprio MEDICO |
| GET    | `/api/atendimentos/{id}`               | Busca atendimento                          | ADMIN, RECEPCAO, o MEDICO da consulta |
| GET    | `/api/atendimentos/{id}/historico`     | Mudanças de status (quem, papel e quando)  | ADMIN, RECEPCAO, o MEDICO da consulta |
| POST   | `/api/atendimentos/{id}/chamar`        | `AGUARDANDO` → `CHAMADO`                   | ADMIN, RECEPCAO, o MEDICO da consulta |
| POST   | `/api/atendimentos/{id}/iniciar`       | `CHAMADO` → `EM_ATENDIMENTO`               | ADMIN, RECEPCAO, o MEDICO da consulta |
| POST   | `/api/atendimentos/{id}/finalizar`     | `EM_ATENDIMENTO` → `FINALIZADO`            | ADMIN, RECEPCAO, o MEDICO da consulta |
| POST   | `/api/atendimentos/{id}/nao-compareceu` | `CHAMADO` → `NAO_COMPARECEU`              | ADMIN, RECEPCAO, o MEDICO da consulta |
| POST   | `/api/atendimentos/{id}/cancelar`      | `AGUARDANDO`/`CHAMADO` → `CANCELADO` (`motivo` obrigatório) | ADMIN, RECEPCAO, o MEDICO da consulta |
| POST   | `/api/atendimentos/{id}/prontuario` | Registra evolução definitiva (201), uma por atendimento em andamento | MEDICO responsável |
| POST   | `/api/prontuarios/{id}/adendos` | Acrescenta correção sem modificar o original (201) | MEDICO autor |
| GET    | `/api/pacientes/{id}/prontuario?page=&size=` | Histórico clínico paginado; acesso conforme vínculo | PACIENTE próprio, MEDICO autorizado |
| POST   | `/api/pacientes/{id}/prontuario/acesso-administrativo?page=&size=` | Leitura clínica justificada e auditada | ADMIN |
| GET    | `/api/notificacoes?somenteNaoLidas=&page=&size=` | Central individual de notificações | PACIENTE |
| PATCH  | `/api/notificacoes/{id}/lida` | Marca como lida (204, idempotente) | PACIENTE |
| GET    | `/api/notificacoes/envios?estado=&page=&size=` | Monitor de envios internos | ADMIN |

"Equipe" = ADMIN e RECEPCAO. Swagger (`/swagger-ui.html`, `/v3/api-docs`) e `/actuator/health` são públicos.

Filtros de `GET /api/consultas`: `medicoId`, `pacienteId`, `status` (`AGENDADA`/`CANCELADA`),
`de` e `ate` (ISO-8601, filtram pelo início), `page`, `size` (máx. 100), `sort` (padrão `inicio,asc`).

Todas as listagens recebem `id,asc` como último critério de ordenação (a menos que `sort` já inclua `id`),
então itens empatados no critério principal não se repetem nem somem entre páginas.

Os horários de agendamento (`inicio`) e reagendamento (`novoInicio`) devem estar em minuto exato:
segundos ou frações de segundo são rejeitados com 400 (não são truncados). O mesmo vale para `inicio`/`fim` de bloqueios.

Parâmetros de `GET /api/medicos/{id}/horarios-disponiveis`: `de` e `ate` (datas ISO-8601, obrigatórias, no fuso da
aplicação, `ate` inclusive; no máximo 31 dias). A resposta traz só os inícios livres (grade :00/:30 no fuso da aplicação),
sem intervalos, bloqueios, férias, feriados, consultas agendadas e horários
que já passaram — não revela quem ocupa os horários. Médico sem agenda configurada → 422.

### Autenticação e papéis

- **Login** (`POST /api/auth/login`) devolve um **access token** JWT (HS256, 15 min por padrão) e um **refresh token**
  opaco (7 dias). O access token leva `sub` (id do usuário), `papel`, `pacienteId`/`medicoId` e o id da sessão (`sid`).
- **Senhas** são gravadas só como hash **BCrypt** (`CHECK` de formato no banco). E-mail inexistente, senha errada e
  usuário desativado recebem a mesma resposta (401 "E-mail ou senha inválidos").
- **Política de senha** (cadastro de usuários e admin inicial): 12 a 72 caracteres e no máximo 72 bytes em UTF-8 (o
  limite do BCrypt; acentos ocupam 2 bytes), com maiúscula, minúscula e número, pelo menos 6 caracteres diferentes,
  sem ser senha comum ou de exemplo (`Password2030!`, `Senha@123456`…) e sem conter o nome do e-mail.
- **Limite de tentativas**: 5 falhas do mesmo e-mail ou 50 do mesmo IP em 15 min bloqueiam o login por 15 min
  (**429** com `Retry-After`, mesmo com a senha certa). E-mails sem conta também contam, para o 429 não revelar quais
  existem; e-mail e IP ficam no banco só como SHA-256. Login com sucesso zera o contador do e-mail. Atrás de proxy
  reverso, configure `server.forward-headers-strategy` para o IP real chegar à API; sem isso todos os clientes
  dividem o limite do IP do proxy.
- **Refresh token**: no banco fica só o SHA-256 dele, em `sessoes`. Cada renovação gera um par novo e invalida o
  refresh anterior; todos os já trocados ficam em `sessoes_refresh_tokens_usados`, e reapresentar **qualquer** um
  deles (de qualquer geração) é tratado como roubo e **revoga a sessão inteira**.
- **Prazo absoluto**: a sessão dura no máximo `APP_SESSAO_DURACAO_MAXIMA` (30 dias) desde o login; as renovações não
  a estendem além disso.
- **Sessão e usuário**: cada requisição confere no banco que a sessão (`sid`) está ativa e é do usuário do token
  (`sub`). Papel e `pacienteId`/`medicoId` vêm do cadastro atual, não das claims: token alterado não ganha permissão e
  mudança de papel vale na requisição seguinte.
- **Logout** revoga a sessão: o access token dela para de valer na hora, sem esperar expirar. Desativar um usuário
  revoga todas as sessões dele.
- No **Swagger**, clique em *Authorize* e cole o `accessToken` (sem o prefixo `Bearer`).

| Papel | Pode |
|-------|------|
| `ADMIN` | Tudo: gerencia usuários, médicos, documentos legais e feriados, além do que a recepção faz |
| `RECEPCAO` | Cadastra e consulta pacientes, agenda, cancela e reagenda consultas de qualquer paciente, registra aceites, define agenda semanal, bloqueios e férias de qualquer médico |
| `MEDICO` | Consulta só a própria agenda (lista, detalhe e histórico de horários); define a própria agenda semanal, bloqueios e férias; não agenda, cancela nem reagenda |
| `PACIENTE` | Vê o próprio cadastro, as próprias consultas e aceites; agenda, cancela e reagenda só as próprias consultas |

Horários disponíveis e a lista de feriados são visíveis a qualquer usuário autenticado. Agenda semanal, bloqueios e
férias de outro médico → **403** para o MEDICO; PACIENTE recebe 403 nessas rotas. Cadastrar e remover feriados é só
do ADMIN.

Como o isolamento é garantido:

- regras por URL e papel no `SecurityConfig` (o que não está listado é negado);
- checagem de dono nos serviços e controllers (`UsuarioLogado`): dado de outra pessoa → **404** (não revela que
  existe); pedir explicitamente a lista de outra pessoa (`pacienteId`/`medicoId` alheio) → **403**; na listagem de
  consultas sem filtro, paciente e médico recebem só as suas.
- **Responsável** por cancelamento e reagendamento: a consulta grava `cancelada_por_id`/`cancelada_por_papel`
  (resposta: `canceladaPor`) e cada linha do histórico grava `reagendada_por_id`/`reagendada_por_papel`
  (resposta: `reagendadaPor`). Registros anteriores à V5 ficam com `null`.
- **Dados pessoais do paciente mascarados para a equipe**: cadastro, listagem e detalhe retornam CPF, e-mail e
  telefone mascarados. O próprio paciente lê seu cadastro completo; ADMIN/RECEPCAO só através de
  POST `/api/pacientes/{id}/dados-completos` com motivo estruturado, por exemplo
  `{"motivo":"CONFERENCIA_CADASTRAL"}`. Médicos continuam limitados aos resumos das próprias consultas e filas.
- **Auditoria V10**: registra acessos aos cadastros, aceites, consultas e filas e alterações cadastrais.
  O administrador consulta a trilha em `GET /api/pacientes/{id}/auditoria`. Registra identificadores,
  papel, operação, instante, motivo estruturado e nomes de campos alterados; não grava valores anteriores/novos.
- **Aceites**: novos registros identificam `registradoPor` e `modalidade` (PROPRIO ou ASSISTIDO).
  Aceites anteriores conservam autoria desconhecida (null); repetir não altera o autor original.

### Exemplos (dados fictícios)

```bash
# login com o admin inicial do .env (exemplo fictício) e uso do token
curl -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' -d '{
  "email": "admin@exemplo.com", "senha": "<senha do .env>"}'
# → {"tipo":"Bearer","accessToken":"eyJ...","expiraEmSegundos":900,"refreshToken":"...","refreshExpiraEmSegundos":604800}
TOKEN='eyJ...'     # accessToken da resposta
alias api='curl -H "Authorization: Bearer $TOKEN"'

api -X POST localhost:8080/api/pacientes -H 'Content-Type: application/json' -d '{
  "nome": "Maria Fictícia da Silva", "cpf": "52998224725",
  "email": "maria.ficticia@exemplo.com", "telefone": "11987654321", "dataNascimento": "1990-05-20"}'

api -X POST localhost:8080/api/medicos -H 'Content-Type: application/json' -d '{
  "nome": "Dr. João Exemplo", "crm": "123456/SP", "especialidade": "CARDIOLOGIA",
  "email": "joao.exemplo@exemplo.com"}'

api -X POST localhost:8080/api/consultas -H 'Content-Type: application/json' -d '{
  "pacienteId": 1, "medicoId": 1, "inicio": "2030-01-15T14:00:00-03:00"}'

api -X POST localhost:8080/api/consultas/1/cancelamento -H 'Content-Type: application/json' -d '{
  "motivo": "Paciente pediu para remarcar"}'

api -X POST localhost:8080/api/consultas/1/reagendamento -H 'Content-Type: application/json' -d '{
  "novoInicio": "2030-01-16T10:00:00-03:00", "motivo": "Paciente pediu outro horário"}'

api localhost:8080/api/consultas/1/historico-horarios

api 'localhost:8080/api/consultas?medicoId=1&status=AGENDADA&page=0&size=10'

# documentos legais: cadastra, coloca em vigor e registra o aceite do paciente
api -X POST localhost:8080/api/documentos-legais -H 'Content-Type: application/json' -d '{
  "tipo": "TERMOS_DE_USO", "versao": "1.0", "titulo": "Termos de Uso da Clínica Exemplo",
  "conteudo": "Texto fictício dos termos de uso da Clínica Exemplo."}'

api -X POST localhost:8080/api/documentos-legais/1/ativacao          # vigente a partir de agora
api -X POST localhost:8080/api/documentos-legais/2/ativacao -H 'Content-Type: application/json' -d '{
  "vigenteDesde": "2030-02-01T00:00:00-03:00"}'                         # programada

api localhost:8080/api/pacientes/1/aceites/pendencias
api -X POST localhost:8080/api/pacientes/1/aceites -H 'Content-Type: application/json' -d '{"documentoId": 1}'
api localhost:8080/api/pacientes/1/aceites
```

```bash
# usuários (ADMIN): recepção e um paciente vinculado ao cadastro 1
api -X POST localhost:8080/api/usuarios -H 'Content-Type: application/json' -d '{
  "email": "recepcao@exemplo.com", "senha": "Balcao-Azul-2030", "papel": "RECEPCAO"}'
api -X POST localhost:8080/api/usuarios -H 'Content-Type: application/json' -d '{
  "email": "maria.ficticia@exemplo.com", "senha": "Jardim-Norte-77", "papel": "PACIENTE", "pacienteId": 1}'

# renovação e logout
curl -X POST localhost:8080/api/auth/renovacao -H 'Content-Type: application/json' -d '{"refreshToken": "<refreshToken>"}'
api -X POST localhost:8080/api/auth/logout     # 204; o token deixa de valer
```

```bash
# disponibilidade (ADMIN, RECEPCAO ou o próprio médico): agenda semanal com manhã e tarde na segunda e almoço
api -X PUT localhost:8080/api/medicos/1/agenda-semanal -H 'Content-Type: application/json' -d '{
  "horarios": [
    {"diaSemana": "SEGUNDA", "inicio": "08:00", "fim": "12:30"},
    {"diaSemana": "SEGUNDA", "inicio": "14:00", "fim": "18:00"},
    {"diaSemana": "TERCA",   "inicio": "08:00", "fim": "17:00"}],
  "intervalos": [
    {"diaSemana": "TERCA", "tipo": "ALMOCO",   "inicio": "12:00", "fim": "13:00"},
    {"diaSemana": "TERCA", "tipo": "DESCANSO", "inicio": "15:00", "fim": "15:30"}]}'
# → {"medicoId":1,"agendaConfigurada":true,"fusoHorario":"America/Sao_Paulo","horarios":[...],"intervalos":[...],
#    "consultasForaDaDisponibilidade":[]}

api 'localhost:8080/api/medicos/1/horarios-disponiveis?de=2030-01-14&ate=2030-01-18'
# → {"medicoId":1,"de":"2030-01-14","ate":"2030-01-18","fusoHorario":"America/Sao_Paulo","duracaoMinutos":30,
#    "horarios":[{"inicio":"2030-01-14T08:00:00-03:00","fim":"2030-01-14T08:30:00-03:00"}, ...]}

api -X POST localhost:8080/api/medicos/1/bloqueios -H 'Content-Type: application/json' -d '{
  "inicio": "2030-01-15T14:00:00-03:00", "fim": "2030-01-15T17:00:00-03:00", "motivo": "Congresso médico"}'
# → 201 {"id":1,"medicoId":1,"tipo":"BLOQUEIO","inicio":"2030-01-15T14:00:00-03:00","fim":"2030-01-15T17:00:00-03:00",
#    "motivo":"Congresso médico","criadoEm":"...","criadoPor":{...}}

api -X POST localhost:8080/api/medicos/1/ferias -H 'Content-Type: application/json' -d '{
  "dataInicio": "2030-07-01", "dataFim": "2030-07-15", "motivo": "Férias de julho"}'
# → 201 {"id":2,"tipo":"FERIAS","inicio":"2030-07-01T00:00:00-03:00","fim":"2030-07-16T00:00:00-03:00",...}

api localhost:8080/api/medicos/1/bloqueios
api -X DELETE localhost:8080/api/medicos/1/bloqueios/1        # 204

# feriados (ADMIN): vale para todos os médicos com agenda configurada
api -X POST localhost:8080/api/feriados -H 'Content-Type: application/json' -d '{
  "data": "2030-12-25", "descricao": "Natal"}'
# → 201 {"id":1,"data":"2030-12-25","descricao":"Natal","consultasAfetadas":[]}
api 'localhost:8080/api/feriados?de=2030-01-01&ate=2030-12-31'
```

Situações de uma versão: `RASCUNHO` (cadastrada, sem vigência), `PROGRAMADA` (vigência futura), `VIGENTE`
(a de vigência mais recente que já chegou) e `SUBSTITUIDA` (houve versão mais nova em vigor).

### Erros (RFC 9457 — `application/problem+json`)

| HTTP | Quando                                                                 |
|------|------------------------------------------------------------------------|
| 401  | Sem token, token inválido/expirado, sessão encerrada (logout, refresh reutilizado, usuário desativado) ou login inválido (`title` "Não autenticado", cabeçalho `WWW-Authenticate: Bearer`) |
| 429  | Login bloqueado por excesso de falhas do mesmo e-mail ou IP (`title` "Muitas tentativas", cabeçalho `Retry-After` em segundos) |
| 403  | Papel sem permissão para a rota ou operação, filtro por paciente/médico de outra pessoa, médico alterando ou consultando agenda, bloqueios ou férias de outro médico, check-in feito por quem não é da equipe, fila de outro médico (`title` "Acesso negado") |
| 400  | Campos inválidos (com lista `erros`), horário com segundos, JSON malformado, parâmetro inválido |
| 404  | Paciente, médico, consulta, usuário, documento legal, bloqueio, feriado ou atendimento inexistente — ou que pertence a outra pessoa |
| 409  | Horário ocupado (médico ou paciente), CPF/CRM/e-mail duplicado (inclusive e-mail de usuário, paciente/médico que já tem usuário), versão ou conteúdo de documento repetido no mesmo tipo, versão já ativada, feriado já cadastrado na data, check-in repetido da mesma consulta, médico que já está com um paciente em atendimento, **bloqueio ou férias que cruzam consulta agendada** (com a lista `consultas`), registro alterado por outra requisição, lock não obtido dentro do `DB_LOCK_TIMEOUT` (`title` "Conflito de concorrência") |
| 422  | Usuário com vínculo incompatível com o papel, ADMIN desativando a si mesmo, agendamento no passado, cancelamento ou reagendamento fora do prazo, consulta já cancelada, reagendamento de consulta cancelada, novo horário no passado ou igual ao atual, vigência no passado ou anterior à última do tipo, aceite de versão em rascunho ou substituída, **agendamento sem aceite da versão em vigor** (`title` "Aceite de documentos legais pendente", com a lista `documentosPendentes`), **agendamento ou reagendamento fora da disponibilidade do médico**, agenda semanal inválida (período ou intervalo sem minuto exato, fim antes do início, período menor que 30 min, intervalo fora de um período de atendimento, sobreposição no mesmo dia), bloqueio já terminado ou maior que 366 dias, férias com último dia antes do primeiro, feriado em data passada, horários disponíveis com período inválido (mais de 31 dias, `ate` antes de `de`) ou de médico sem agenda configurada, check-in de consulta cancelada ou fora da janela (mais de 1h antes ou depois do fim), chamar o próximo com a fila vazia, mudança de status não permitida no atendimento (ex.: iniciar sem chamar, atendimento já encerrado) |
| 503  | Comando SQL excedeu o `DB_STATEMENT_TIMEOUT` ou não houve conexão livre no pool (com `Retry-After`) |

```json
{ "status": 409, "title": "Conflito", "detail": "O médico já possui consulta agendada nesse horário", "instance": "/api/consultas" }
```

```json
{ "status": 422, "title": "Regra de negócio violada", "detail": "O horário está fora da disponibilidade do médico: intervalo de almoço", "instance": "/api/consultas" }
```

```json
{ "status": 409, "title": "Conflito", "detail": "O período cruza consultas já agendadas do médico; remarque ou cancele essas consultas antes de bloquear a agenda", "instance": "/api/medicos/1/bloqueios", "consultas": [12, 15] }
```

Motivos possíveis no 422 de disponibilidade: `fora do horário de atendimento`, `intervalo de almoço`,
`intervalo de descanso`, `agenda bloqueada`, `médico em férias` e `feriado (<descrição>)`.

---

## Arquitetura

```
controller/   HTTP: rotas, validação de entrada (@Valid), códigos de status
security/     SecurityConfig (regras por URL), emissão/validação de JWT, UsuarioLogado (checagens de dono), admin inicial
service/      Regras de negócio e limites de transação (@Transactional)
repository/   Spring Data JPA: consultas, locks pessimistas, Specifications
domain/       Entidades JPA e regras intrínsecas (duração, status, prazos, horário no passado)
dto/          Records de entrada/saída — entidades nunca são expostas
exception/    Exceções de negócio + GlobalExceptionHandler (ProblemDetail)
config/       Clock injetável, fuso de exibição, OpenAPI
db/migration  Migrations Flyway versionadas (V1 tabelas, V2 exclusion constraints, V3 histórico de horários,
              V4 documentos legais e aceites, V5 usuários, sessões e responsáveis por cancelamento/reagendamento,
              V6 disponibilidade médica: horários, intervalos, bloqueios/férias, feriados e `agenda_configurada`,
              V7 atendimentos (check-in e fila) e histórico de status, V8 prazo absoluto das sessões,
              refresh tokens já usados e tentativas de login, V9 exclusividade e índice de pendências da fila,
              V10 auditoria de pacientes e autoria dos aceites, V11 prontuário eletrônico,
              V12 notificações internas e transactional outbox)
```

## Regras de negócio e como são garantidas

### Frontend (NH-12A)

React + TypeScript em `frontend/`, login integrado à API, renovação de sessão, menu por perfil e tema.
Consulte [frontend/README.md](frontend/README.md) para executar.

### Indicadores de gestão (NH-11)

Rotas agregadas de operação, ocupação, especialidades, financeiro e CSV:
ver [docs/nh11.md](docs/nh11.md). V14 adiciona índices para consultas por período.

### Financeiro interno (NH-10)

V13: procedimentos, cobranças, pagamentos parciais, descontos, estornos, despesas e caixa.
As rotas e regras estão em [docs/nh10.md](docs/nh10.md). Nenhuma operação movimenta dinheiro real.

### Notificações internas (NH-09)

Agendamento, reagendamento, cancelamento e chamada geram eventos no outbox na mesma transação.
Lembretes são programados 24h e 2h antes se essas janelas ainda estiverem no futuro; os pendentes
antigos são descartados ao reagendar/cancelar. Um scheduler processa até 20 eventos por ciclo, em
transações separadas, com idempotência, descarte de lembretes vencidos/obsoletos e retentativas com
espera exponencial até cinco falhas. A entrega interna e a mudança para ENVIADA são atômicas.
O estado ENVIADA significa disponível no portal, não mensagem externa. Nenhum e-mail, SMS ou
WhatsApp é enviado nesta versão. As notificações não incluem diagnóstico nem conteúdo clínico.
Configuração: APP_NOTIFICACOES_SCHEDULER_HABILITADO (true), APP_NOTIFICACOES_INTERVALO_MS (1000).

### Prontuário eletrônico (NH-08)

A evolução é definitiva na inserção e pertence a um atendimento em andamento. O médico responsável
informa os dados clínicos, inclusive sinais vitais; o sistema só os registra. A correção usa um adendo
vinculado à evolução original, pelo mesmo autor. A finalização da fila não cria prontuário automaticamente
e os atendimentos legados sem registro clínico continuam válidos.

Paciente lê os próprios registros; médico em atendimento lê o histórico do paciente e, fora dele,
somente os registros próprios; administrador consulta com justificativa estruturada
(`AUDITORIA_CLINICA`, `GESTAO_INCIDENTE` ou `SOLICITACAO_PACIENTE`). Recepção não consulta conteúdo clínico.
Nenhum perfil pode sobrescrever ou excluir informações clínicas. Auditoria guarda identificadores e ação,
sem anamnese, diagnóstico ou prescrição. Leituras clínicas enviam `Cache-Control: no-store`.

Os campos de prescrição são registro clínico de autoria médica, não receita eletrônica assinada.
Atestado, assinatura digital, anexos e recomendação automática não integram esta etapa.

| Regra | Implementação |
|---|---|
| Consulta dura 30 min | `fim = inicio + 30min` no domínio + `CHECK` no banco |
| Médico sem horários sobrepostos | Verificação no serviço (`EXISTS` com a mesma expressão `tstzrange` da constraint, usando o índice GiST) + `EXCLUDE USING gist (medico_id WITH =, tstzrange(inicio,fim) WITH &&) WHERE status='AGENDADA'` |
| Paciente sem consultas simultâneas | Idem, por `paciente_id` |
| Sem agendamento no passado | `Consulta.agendar` compara com o `Clock` injetado (início deve ser posterior a "agora") |
| Cancelamento até 2h antes | `Consulta.cancelar` (via `podeSerCanceladaEm`; consulta já cancelada → 422) (exatamente 2h antes ainda é permitido) |
| Canceladas no histórico | Cancelamento lógico: `status=CANCELADA`, `motivo_cancelamento`, `cancelada_em`; nada é apagado. Canceladas saem da exclusion constraint e liberam o horário |
| Reagendamento até 2h antes | `Consulta.validarReagendamento` (via `podeSerReagendadaEm`) compara com o horário **atual** da consulta (exatamente 2h antes ainda é permitido). O novo horário deve estar no futuro e ser diferente do atual; a duração continua 30 min |
| Consulta cancelada não é reagendada | `Consulta.validarReagendamento`, chamado depois de travar a consulta → 422 |
| Conflito no novo horário | Mesma verificação do agendamento para médico e paciente, ignorando a própria consulta (pode deslocar dentro do próprio horário) + exclusion constraints da V2 |
| Histórico de horários | A consulta mantém o mesmo id; cada reagendamento grava `inicio/fim_anterior`, `inicio/fim_novo`, `motivo` (opcional) e `reagendada_em` em `consultas_historico_horarios`. Uma trigger (V3) impede `UPDATE`/`DELETE` nessa tabela |
| Documentos legais versionados | `documentos_legais`: versão única por tipo (`uk_documentos_legais_tipo_versao`), conteúdo gravado exatamente como enviado. Trigger (V4) impede alterar conteúdo, versão, título, hash e excluir; a vigência só pode ser definida uma vez |
| Hash SHA-256 | Calculado na aplicação sobre o conteúdo em UTF-8 (hex minúsculo) e conferido por `CHECK` no banco (`encode(sha256(convert_to(conteudo,'UTF8')),'hex')`); conteúdo repetido no mesmo tipo → 409 |
| Ativação de versão | `POST /ativacao` define `vigente_desde` (agora ou data futura). Não pode ser passado nem anterior/igual à última vigência do tipo (422); `UNIQUE (tipo, vigente_desde)` no banco. A versão em vigor de um tipo é a de maior `vigente_desde` que já chegou |
| Aceite | Registra paciente, versão (`documento_id`), hash do texto aceito e `aceito_em`. Só versão em vigor ou programada (rascunho/substituída → 422). FK composta `(documento_id, hash_sha256)` garante que o hash é o do documento. Repetir o aceite devolve o original (200) — `UNIQUE (paciente_id, documento_id)` |
| Histórico de aceites permanente | Entidade `@Immutable`, repositório sem operações de exclusão e trigger (V4) que impede `UPDATE`/`DELETE`/`TRUNCATE`; o paciente com aceites também não pode ser excluído (FK) |
| Agendar exige aceite da versão em vigor | `AceiteService.exigirAceitesVigentes` dentro da transação do agendamento, depois dos locks: se faltar aceite de alguma versão em vigor → 422 com `documentosPendentes`. Sem nenhuma versão em vigor, nada é exigido |
| Nova versão exige novo aceite | O aceite vale para a versão (`documento_id`); quando outra entra em vigor, a pendência volta até o paciente aceitá-la |
| Consultas já agendadas preservadas | A ativação não toca em consultas; reagendamento e cancelamento de consultas existentes não exigem novo aceite |
| Médicos sem agenda continuam livres | `medicos.agenda_configurada` (V6, padrão `FALSE`, inclusive para todos os médicos já existentes): enquanto falso, o médico atende sem restrição de horário, como antes. O primeiro `PUT /agenda-semanal` liga a regra de vez para aquele médico (não volta atrás) |
| Agenda semanal | Períodos de atendimento por dia da semana (`SEGUNDA` a `DOMINGO`), vários por dia, em hora local do fuso `APP_TIMEZONE`, minuto exato e fim exclusivo; cada período comporta ao menos uma consulta (≥ 30 min). Intervalos `ALMOCO`/`DESCANSO` precisam estar dentro de um período do mesmo dia. O `PUT` substitui a agenda inteira (lista vazia: não atende em nenhum dia). Validado em `AgendaSemanal.validar` (sobreposição → 422) + `CHECK`s e exclusion constraints `ex_horarios_atendimento_sem_sobreposicao`/`ex_intervalos_atendimento_sem_sobreposicao` no banco |
| Agendar/reagendar só na disponibilidade | `VerificadorDeDisponibilidade.exigirDisponivel`, com o médico já travado, no agendamento e no reagendamento: a consulta tem de caber inteira num período do dia (nunca atravessa a meia-noite), sem cruzar intervalo, bloqueio, férias nem feriado → senão 422 "O horário está fora da disponibilidade do médico: <motivo>". Médico sem agenda configurada não é verificado |
| Bloqueios e férias | `bloqueios_agenda`, intervalo `[inicio, fim)` em instantes, com quem criou (`criado_por_id`/`criado_por_papel`). Férias são dias inteiros no fuso da aplicação (do início de `dataInicio` ao fim de `dataFim`). Não pode bloquear período já terminado nem maior que 366 dias (422); bloqueios podem se sobrepor entre si. Assim como os feriados, só restringem agendamentos de médicos com agenda configurada |
| Feriados | `feriados` (data única, `uk_feriados_data`): o dia inteiro, no fuso da aplicação, fica indisponível para todos os médicos com agenda configurada. Data passada → 422; data repetida → 409 |
| Consultas existentes preservadas na disponibilidade | Mudar a agenda não altera consultas: as futuras que ficarem fora voltam em `consultasForaDaDisponibilidade`. Bloqueio ou férias que cruzam consulta agendada (só o trecho que ainda não passou) → 409 com os ids em `consultas`, para a equipe remarcar ou cancelar antes. Feriado é cadastrado mesmo com consultas no dia e devolve os ids em `consultasAfetadas`. Uma consulta já agendada só é verificada de novo se for reagendada |
| Horários disponíveis | Grade de 30 min (:00/:30), também exigida para novas consultas e reagendamentos. Até 31 dias, descontando intervalos, bloqueios, férias, feriados, consultas agendadas e horários passados. Não expõe pacientes nem ids de consultas |
| Estados do atendimento | `AGENDADO` (consulta agendada ainda sem check-in; derivado da consulta, sem linha em `atendimentos`) → `AGUARDANDO` (check-in) → `CHAMADO` → `EM_ATENDIMENTO` → `FINALIZADO`; de `CHAMADO` pode ir a `NAO_COMPARECEU`; de `AGUARDANDO` ou `CHAMADO` pode ir a `CANCELADO` (com motivo). `FINALIZADO`, `NAO_COMPARECEU` e `CANCELADO` são finais. Validado em `StatusAtendimento`/`Atendimento` (→ 422) + `CHECK`s da V7 |
| Check-in | Só a equipe (ADMIN, RECEPCAO), só de consulta `AGENDADA` e só de 1h antes do início até o fim do horário (fim exclusivo) → senão 422. Um check-in por consulta (`uk_atendimentos_consulta` → 409). A consulta continua `AGENDADA`; os prazos de cancelamento e reagendamento (até 2h antes) terminam antes de a janela de check-in abrir |
| Fila | Por médico e por dia (no fuso `APP_TIMEZONE`, pelo início da consulta), ordenada pelo horário da consulta e depois pelo horário do check-in. Por padrão mostra só os ativos (`AGUARDANDO`, `CHAMADO`, `EM_ATENDIMENTO`); `incluirEncerrados=true` traz também os finais e `incluirAgendados=true` as consultas do dia sem check-in (`AGENDADO`, sem `id` de atendimento; total em `agendados`). Só quem aguarda recebe `posicao` |
| Chamar o próximo | `POST /api/medicos/{id}/fila/chamar-proximo` chama o primeiro `AGUARDANDO` (consulta mais cedo, depois check-in mais antigo); fila vazia → 422 |
| Tempo de espera e duração | Calculados na resposta, em minutos: `tempoEsperaMinutos` = check-in → início do atendimento (na fila, até agora; cancelado ou ausente, até o encerramento); `duracaoMinutos` = início → término (em andamento, até agora; sem início, `null`) |
| Um paciente por vez | O médico só tem um atendimento `CHAMADO` ou `EM_ATENDIMENTO`, inclusive entre dias: serviço (409) + índice único parcial da V9. Pendências anteriores aparecem em `pendentesAnteriores` e são resolvidas manualmente. Cancelar atendimento cancela também a consulta; finalização e ausência preservam a reserva histórica |
| Médico só na própria fila | Fila de outro médico → 403; atendimento de outro médico → 404 (não revela que existe). FK composta `fk_atendimentos_consulta_medico` garante que o médico do atendimento é o da consulta |
| Histórico do atendimento | Cada mudança grava status anterior/novo, quem fez, papel e quando em `atendimentos_historico_status`; trigger (V7) impede `UPDATE`/`DELETE`/`TRUNCATE`. O check-in entra no histórico como `AGENDADO` → `AGUARDANDO` |
| Agendamento duplicado concorrente | Ver abaixo |

### Concorrência

Duas camadas independentes:

1. **Lock pessimista** (`SELECT ... FOR UPDATE`) na linha do médico e depois na do paciente, sempre nessa
   ordem (ordem fixa evita deadlock). Requisições concorrentes para o mesmo médico ou paciente são
   serializadas; a segunda enxerga a consulta criada pela primeira e recebe 409.
2. **Exclusion constraints do PostgreSQL** (`btree_gist`): garantia final no banco, mesmo para escritas que
   não passem pelo serviço. A violação é traduzida para 409 com mensagem amigável.

No **reagendamento**, a consulta é travada por último: médico → paciente → consulta. O serviço lê antes só os ids
de médico e paciente (projeção, sem carregar a entidade) e carrega a consulta já travada, então valida status, prazo
e conflitos sobre o estado mais recente. Assim:

- reagendamentos e agendamentos concorrentes do mesmo médico ou paciente seguem a mesma ordem de locks (sem deadlock)
  e o segundo enxerga o horário já ocupado (409);
- dois reagendamentos da mesma consulta são aplicados um depois do outro, e o histórico fica encadeado
  (o `inicio_anterior` de cada registro é o `inicio_novo` do anterior);
- reagendamento e cancelamento simultâneos se serializam no lock da consulta: se o cancelamento vem primeiro,
  o reagendamento recebe 422.

O `@Version` da consulta e as exclusion constraints continuam como garantia final (409).

**Relógio lido depois dos locks.** O "agora" usado nas regras de prazo e gravado em `criado_em`, `cancelada_em` e
`reagendada_em` é lido depois que os locks são obtidos (antes deles há só uma rejeição barata de horário no passado).
Assim uma requisição que esperou no lock não valida o prazo de 2h com um horário velho, e a ordem de `reagendada_em`
segue a ordem real de aplicação dos reagendamentos.

**Timeouts.** Toda conexão do pool sai com `lock_timeout` e `statement_timeout` definidos, e a espera por conexão é
limitada: uma transação travada não prende as demais requisições nem esgota o pool. Lock não obtido → 409
("Conflito de concorrência", pode tentar de novo); comando lento ou pool esgotado → 503 com `Retry-After`.

**Documentos legais.** Um lock consultivo do PostgreSQL (`pg_advisory_xact_lock`, liberado no fim da transação) separa
a ativação de versões dos agendamentos e aceites:

- a **ativação** pega o lock em modo exclusivo e só então lê o relógio: espera os agendamentos e aceites em andamento
  terminarem, e a vigência imediata fica posterior a todos eles. Ativações simultâneas também se serializam
  (a mesma versão: uma 200 e as demais 409; versões diferentes: cada uma posterior à anterior);
- **agendamento** e **aceite** pegam o lock em modo compartilhado (não se bloqueiam entre si) e checam a vigência
  dentro dele: nenhum agendamento sem aceite é criado depois que uma versão nova entrou em vigor, e nenhum aceite de
  versão já substituída é gravado;
- aceites simultâneos do mesmo paciente se serializam no lock da linha do paciente (o mesmo do agendamento): um 201 e
  os demais 200 com o mesmo registro; `uk_aceites_paciente_documento` é a garantia final.

A ordem de locks do agendamento continua médico → paciente → lock de vigência, e a ativação não trava linhas, então
não há ciclo (sem deadlock). A espera também é limitada pelo `DB_LOCK_TIMEOUT` (409).

**Disponibilidade médica.** Toda alteração de agenda trava a linha do médico (`SELECT ... FOR UPDATE`), o mesmo lock
que agendamento e reagendamento pegam primeiro:

- **agenda semanal**, **bloqueio**, **férias** e **remoção de bloqueio** pegam o lock do médico antes de verificar e
  gravar. Um agendamento nunca é validado contra uma agenda pela metade, e uma consulta não entra no período entre a
  verificação de conflitos e a gravação do bloqueio (ou o bloqueio vê a consulta e recebe 409, ou a consulta espera e,
  se o médico tem agenda configurada, recebe 422). Duas definições simultâneas da agenda são aplicadas uma depois da outra (vale a última);
- **feriados** valem para todos os médicos, então não há linha para travar: um lock consultivo
  (`pg_advisory_xact_lock`, `TravaDosFeriados`, chave diferente da de documentos legais) é pego em modo **exclusivo**
  no cadastro e em modo **compartilhado** no agendamento/reagendamento de médico com agenda configurada. Ou o
  agendamento termina antes e a consulta aparece em `consultasAfetadas`, ou espera e enxerga o feriado (422).
  Cadastros simultâneos da mesma data se serializam: um 201 e os demais 409;
- as exclusion constraints da V6 (`ex_horarios_atendimento_sem_sobreposicao`, `ex_intervalos_atendimento_sem_sobreposicao`)
  e `uk_feriados_data` são a garantia final (409 com mensagem amigável).

A ordem de locks fica médico → paciente → lock de vigência → lock dos feriados no agendamento, e médico → paciente →
consulta → lock dos feriados no reagendamento; as alterações de agenda só travam o médico e o cadastro de feriado só
pega o lock consultivo, então não há ciclo. Toda espera é limitada pelo `DB_LOCK_TIMEOUT` (409 "Conflito de
concorrência").

**Check-in e fila.** O check-in trava a linha da consulta (`SELECT ... FOR UPDATE`) antes de verificar se já existe
atendimento, então check-ins simultâneos da mesma consulta se serializam (um 201, os demais 409); cancelamento e
reagendamento da mesma consulta pegam o mesmo lock. Toda mudança de status trava a linha do atendimento, valida a
transição sobre o estado mais recente e grava o histórico na mesma transação: a mesma ação repetida ao mesmo tempo
dá um 200 e os demais 422. O índice único parcial da V9 impede que o médico tenha dois pacientes chamados ou em
atendimento ao mesmo tempo. "Chamar o próximo" escolhe e trava o primeiro paciente com `SELECT ... FOR UPDATE`;
conflitos de ocupação recebem 409. `@Version` no atendimento e
`uk_atendimentos_consulta` são a garantia final (409).

Intervalos são semiabertos `[inicio, fim)`: uma consulta às 09:30 pode seguir outra das 09:00.
