# NH-07 — Revisão de qualidade e segurança do backend Nexus Health

Data: 06/12/2026 · Escopo: estado atual da árvore de trabalho (commit base `e17b347` + mudanças locais não commitadas) · Migrations V1–V7.

Esta revisão **não altera código**. Nenhuma correção foi implementada; os itens abaixo são recomendações.

## 1. Resumo

| Verificação | Resultado |
|---|---|
| Suíte de testes (`mvn -o test`, executada nesta revisão) | **590 executados, 0 falhas, 0 erros, 0 pulados** (baseline confirmada) |
| Contagem estática | 519 `@Test` + 13 `@ParameterizedTest` (44 execuções) + 9 `@RepeatedTest(3)` (27 execuções) = 590 |
| Banco nos testes | PostgreSQL 17 embarcado (zonky). Não há H2, então constraints GiST, triggers e locks são exercitados de verdade |
| Migrations | V1 a V7, coerentes com o README |
| Rotas do README × controllers × `SecurityConfig` | 50 rotas conferidas, sem divergência |

**Gravidade dos achados**

| Gravidade | Qtde | Itens |
|---|---|---|
| Crítica | 0 | — |
| Alta | 3 | A1 a A3 |
| Média | 12 | M1 a M12 |
| Baixa | 14 | B1 a B14 |

Não há falha crítica. A base é sólida: as regras ficam no domínio, há lock pessimista e, por último, constraints no banco. Os riscos maiores estão em três pontos: a sessão confia nas claims do JWT, o login não tem limite de tentativas e um atendimento esquecido aberto trava o médico. Há também divergências entre `docs/implementacao-fila.md` e o código.

Critérios de gravidade:
- **Crítica:** explorável sem pré-condição, com vazamento ou corrupção em massa.
- **Alta:** impacto alto com pré-condição realista, ou bloqueio operacional recorrente.
- **Média:** risco relevante com mitigação parcial, ou inconsistência que leva a erro de integração.
- **Baixa:** higiene, robustez ou melhoria.

Cada item é marcado como *fato* (verificado no código) ou *hipótese* (depende de execução ou de contexto não verificado).

---

## 2. Achados — Alta

### A1. A sessão não vincula o token ao dono, e papel e vínculos vêm só das claims
- **Área:** sessões e tokens, permissões. *Fato.*
- **Evidência:**
  - `security/SessaoAtivaValidator.java:42` faz só `sessaoRepository.estaAtiva(sessaoId, clock.instant())`.
  - A consulta `SessaoRepository.java:27-31` filtra por `s.id`, `revogadaEm`, `expiraEm` e `usuario.ativo`, mas **não compara `s.usuario.id` com o `sub`** do token.
  - `TokenService.usuarioDe` (`TokenService.java:81-87`) monta `UsuarioLogado` com `papel`, `pacienteId` e `medicoId` lidos direto das claims.
- **Cenário:** se o segredo HS256 vazar (ou se a aplicação subir com o valor do `.env.exemplo`, ver M1), um PACIENTE faz login, pega o próprio `sid` e assina um token com `papel=ADMIN`. A sessão existe e está ativa, então o validador aceita, e o atacante passa a ler CPF e dados de toda a base.
- **Recomendação:**
  1. `estaAtiva(id, usuarioId, agora)` com `s.usuario.id = :sub`.
  2. Como o banco já é consultado em toda requisição, carregar papel, `pacienteId` e `medicoId` do banco em vez das claims. Mudar o papel de alguém passa a valer na hora.
  3. Médio prazo: chave com `kid` e rotação; avaliar assinatura assimétrica (EdDSA/RS256).

### A2. Login sem limite de tentativas nem bloqueio
- **Área:** sessões e tokens. *Fato.*
- **Evidência:**
  - `service/AutenticacaoService.java:66-80` não tem contador nem atraso.
  - Não há `RateLimit`, `Bucket` nem filtro equivalente no projeto (grep vazio).
  - A política de senha é fraca: mínimo de 8 caracteres com letra e número (`dto/UsuarioRequest.java:17-18`).
- **Cenários:**
  - Força bruta ou credential stuffing contra contas de pacientes e da recepção.
  - Cada POST anônimo executa um BCrypt, o que permite esgotar a CPU (DoS).
- **Recomendação:**
  - Rate limit por IP e por e-mail (Bucket4j ou no gateway).
  - Atraso progressivo ou bloqueio temporário.
  - Auditoria das falhas (sem a senha).
  - Senha mínima de 12 caracteres e checagem contra listas de senhas vazadas.
  - MFA para ADMIN e RECEPCAO.

### A3. Atendimento esquecido em `EM_ATENDIMENTO` trava o médico nos dias seguintes
- **Área:** máquina de estados da fila. *Fato.*
- **Evidência:**
  - `V7__atendimentos_e_fila.sql:45-46`: `CREATE UNIQUE INDEX uk_atendimentos_medico_em_atendimento ON atendimentos (medico_id) WHERE status = 'EM_ATENDIMENTO'`. O índice não considera a data.
  - `AtendimentoService.java:116` checa o mesmo antes de iniciar.
  - Não há `@Scheduled` nem rotina de encerramento no projeto.
- **Cenário:** o médico inicia um atendimento na segunda e não finaliza. Na terça, todo `iniciar` responde 409 ("já está com um paciente em atendimento"). A fila de terça não mostra o atendimento de segunda, que só aparece consultando `data=` da segunda. Atendimentos em `AGUARDANDO` ou `CHAMADO` de dias anteriores também ficam ativos indefinidamente.
- **Recomendação:**
  - Informar no 409 o id do atendimento que está bloqueando.
  - Exibir na fila os atendimentos ativos de dias anteriores.
  - Definir uma política de fechamento (job diário ou encerramento administrativo com motivo), registrada no histórico imutável.

---

## 3. Achados — Média

### M1. Valores de exemplo de segredo e de senha do admin passam na validação de subida
- **Área:** segredos. *Fato.*
- **Evidência:**
  - `.env.exemplo:3` tem um valor fixo para `APP_JWT_SECRET` com mais de 32 bytes.
  - `JwtProperties.java:26-31` valida só o tamanho.
  - `.env.exemplo:6` tem a senha de exemplo do admin, e ela cumpre a regra de `AdministradorInicial.java:54`.
- **Cenário:** alguém faz `cp .env.exemplo .env` e sobe. O segredo JWT e a senha do admin passam a ser públicos, e isso viabiliza A1.
- **Recomendação:**
  - Recusar a subida quando o valor for igual ao de exemplo.
  - Exigir o segredo como Base64 de ≥32 bytes aleatórios.
  - Forçar a troca da senha do admin inicial no primeiro login.

### M2. Credencial fixa do banco e porta do Postgres publicada em todas as interfaces
- **Área:** segredos e infra. *Fato.*
- **Evidência:**
  - `application.yml:7` tem um valor padrão fixo para `DB_PASSWORD`.
  - `docker-compose.yml:8` e `:28` têm credencial fixa.
  - `docker-compose.yml:10` publica `"5432:5432"`.
- **Cenário:** o compose é usado numa VM com IP público, o banco fica acessível com uma credencial conhecida e os dados de saúde podem ser extraídos. A gravidade sobe para Alta se o compose sair da máquina local.
- **Recomendação:**
  - Remover o default do yml, para falhar sem a variável.
  - `${POSTGRES_PASSWORD:?}` vindo do `.env`.
  - Publicar em `127.0.0.1:5432:5432` ou não publicar a porta.

### M3. Sessão renovável indefinidamente; detecção de reuso cobre só uma geração
- **Área:** sessões. *Fato.*
- **Evidência:**
  - `domain/Sessao.java:64-68`: `renovar` faz `expiraEm = agora.plus(validade)` a cada renovação, sem prazo absoluto.
  - `AutenticacaoService.java:92` guarda só o hash anterior.
- **Cenário:** um refresh token roubado, renovado a cada menos de 7 dias, mantém acesso para sempre. Um token de duas gerações atrás recebe 401 mas não revoga a sessão.
- **Recomendação:**
  - Prazo absoluto por sessão (por exemplo, 30 dias desde `criadaEm`).
  - Família de hashes já usados por sessão; reuso de qualquer geração revoga a sessão.

### M4. Não há troca nem redefinição de senha, nem "sair de todas as sessões"
- **Área:** sessões. *Fato:* o endpoint não existe.
- **Cenário:** com a senha comprometida, a única resposta é desativar o usuário.
- **Recomendação:**
  - Troca de senha (exigindo a senha atual) e reset feito pelo ADMIN, ambos chamando `revogarTodasDoUsuario`.
  - Endpoint de logout global.

### M5. Consentimento LGPD pode ser registrado por funcionário sem registro de autoria
- **Área:** privacidade e permissões. *Fato.*
- **Evidência:** `AceiteController.java:46` aceita ADMIN e RECEPCAO, e `AceiteService.java:59-75` chama `AceiteDocumentoLegal.registrar(...)` sem gravar quem executou.
- **Cenário:** a recepção "aceita" os termos para destravar um agendamento, e o registro diz que o próprio paciente aceitou. O consentimento perde valor probatório.
- **Recomendação:**
  - Gravar o autor e o papel, e o tipo de aceite (próprio, presencial ou assistido), como já é feito no cancelamento.
  - Ou restringir o aceite ao PACIENTE.

### M6. A máscara da listagem de pacientes é contornável e a leitura de dados pessoais não é auditada
- **Área:** privacidade. *Fato.*
- **Evidência:** `PacienteService.java:51` mascara na listagem, mas `PacienteController.java:46-48` (GET por id) devolve CPF, e-mail e telefone completos. Os ids são sequenciais (`IDENTITY`).
- **Cenário:** uma conta de recepção comprometida percorre `/api/pacientes/1..N` e extrai a base inteira, sem deixar trilha.
- **Recomendação:**
  - Log de auditoria de acesso a dados pessoais (quem, quando, qual paciente).
  - Alerta ou limite de volume por usuário.
  - CPF completo só em ação explícita.

### M7. `docs/implementacao-fila.md` contradiz a máquina de estados
- **Área:** fila e documentação. *Fato.*
- **Evidência:**
  - A doc, na linha 37, diz "(o `CHAMADO` pode voltar para `AGUARDANDO`)".
  - O código não permite: `StatusAtendimento.java:35` só aceita `CHAMADO -> EM_ATENDIMENTO | NAO_COMPARECEU | CANCELADO`.
  - O banco também não: `ck_atendimentos_historico_status` (V7:59-62) só aceita `AGUARDANDO` como destino a partir de `AGENDADO`.
  - O README está correto.
- **Impacto:** quem integrar pela doc espera uma transição que responde 422. Na operação, um paciente chamado por engano não volta para a fila e só sai por estados terminais.
- **Recomendação:** decidir a regra de negócio. Se o retorno for desejado, ele exige uma V8 (CHECK do histórico e `ck_atendimentos_etapas` com `chamado_em` voltando a NULL). Se não for, corrigir a doc.

### M8. Check-in cancelado por engano não pode ser refeito
- **Área:** agendamento e atendimento. *Fato.*
- **Evidência:** `V7:24` (`uk_atendimentos_consulta UNIQUE (consulta_id)`), `AtendimentoService.java:82` (`existsByConsultaId`) e `CANCELADO` terminal. O Javadoc de `Atendimento.cancelar` cita o "check-in errado" como caso de uso.
- **Cenário:** o check-in é cancelado, o paciente volta, e um novo check-in recebe 409.
- **Recomendação:**
  - Índice único parcial `WHERE status <> 'CANCELADO'` com `existsByConsultaIdAndStatusNot`.
  - Ou uma transição explícita `CANCELADO → AGUARDANDO` com motivo.

### M9. A fila não tem prioridade legal e permite vários `CHAMADO` simultâneos por médico
- **Área:** fila. *Fato; a intenção não está documentada.*
- **Evidência:**
  - A ordenação é `c.inicio, a.checkin_em, a.id` (`AtendimentoRepository`, consulta da fila).
  - `chamarProximo` (`AtendimentoService.java:103-110`) não verifica se já há `CHAMADO` ou `EM_ATENDIMENTO`.
  - `chamar(id)` ignora a ordem.
- **Impacto:** não há tratamento de prioridade (Lei 10.048/2000: idosos, gestantes, PcD), e duas chamadas seguidas deixam dois pacientes chamados.
- **Recomendação:**
  - Atributo de prioridade como primeiro critério de ordenação.
  - Decidir se o médico pode ter mais de um `CHAMADO`; se não puder, usar um índice parcial como o de `EM_ATENDIMENTO`.

### M10. Agendamento em minuto arbitrário fragmenta a grade de horários
- **Área:** regras de agendamento. *Fato.*
- **Evidência:** `MinutoCheioValidator` exige só segundos zerados, enquanto `Disponibilidade.java:80-93` gera a grade de 30 min a partir do início do período.
- **Cenário:** a API aceita uma consulta 08:10–08:40, e os horários 08:00 e 08:30 somem de `horarios-disponiveis`.
- **Recomendação:** em `VerificadorDeDisponibilidade`, exigir início alinhado à grade (ou liberar a grade livre só para a equipe).

### M11. Consultas da fila e de horários disponíveis crescem com o histórico do médico
- **Área:** performance. *Hipótese: o plano de execução não foi medido.*
- **Evidência:**
  - Fila e chamar-próximo filtram por `a.medico_id`. O índice é `(medico_id, checkin_em)` (V7) e não há índice por status nem predicado `c.medico_id`.
  - `ConsultaRepository.java:95-105` usa `c.inicio < :ate and c.fim > :de`, e só o limite superior aproveita `(medico_id, inicio)`.
- **Impacto:** a varredura cobre o histórico inteiro do médico e piora com o tempo e com o polling da tela de fila.
- **Recomendação:**
  - Fila: acrescentar `c.medico_id = :medicoId` e um índice parcial `atendimentos(medico_id) WHERE status IN ('AGUARDANDO','CHAMADO','EM_ATENDIMENTO')`.
  - Horários: como a duração é fixa (CHECK), acrescentar `c.inicio > :de - 30min` ou usar `tstzrange &&` para aproveitar o GiST da V2.
  - Validar tudo com `EXPLAIN ANALYZE` sobre um volume realista.

### M12. Expiração de token não é testada nem testável de forma determinística
- **Área:** testes e sessões. *Fato.*
- **Evidência:**
  - Há testes de token adulterado (`AutenticacaoIntegrationTest:87`) e de sessão revogada, mas nenhum de `exp` vencido nem de `expiraEm` vencido na renovação.
  - `JwtConfig.java:44` usa `JwtValidators.createDefaultWithIssuer`, que valida o tempo com o relógio do sistema (tolerância de 60 s) e ignora o `Clock` injetado.
- **Recomendação:**
  - `JwtTimestampValidator` com `setClock(clock)` e tolerância explícita.
  - Testes de access token expirado (401) e de renovação com sessão expirada.

---

## 4. Achados — Baixa

| # | Área | Achado | Evidência | Recomendação |
|---|---|---|---|---|
| B1 | Doc | Caminho do check-in errado na doc: `/checkin`. O real é `/check-in`, e o caminho da doc cai em `denyAll` (403) | `docs/implementacao-fila.md:22`, `AtendimentoController.java:39` | Corrigir a doc |
| B2 | Doc | A doc cita a branch `feature/autenticacao-jwt` e a baseline "509 testes"; falta o resultado final (590). Atribui a garantia do médico a `uk_consultas_id_medico`, quando quem garante é a FK composta | `docs/implementacao-fila.md:3, 45, 55` | Atualizar |
| B3 | Doc/infra | O README documenta `DB_LOCK_TIMEOUT`, `DB_STATEMENT_TIMEOUT`, `DB_POOL_CONNECTION_TIMEOUT_MS` e `APP_JWT_*_TTL`, mas o serviço `app` do compose não os repassa | `README.md:52-63`, `docker-compose.yml` | Repassar no compose ou documentar a limitação |
| B4 | Segurança | Swagger e `/v3/api-docs` públicos em qualquer ambiente | `SecurityConfig.java:45` | Desligar no perfil de produção ou exigir ADMIN |
| B5 | Privacidade | Paginação aceita `sort` por qualquer propriedade, inclusive aninhada (por exemplo `paciente.cpf`), o que pode servir de oráculo de campo mascarado. *Hipótese* | `Paginacao.java:19-25` | Lista de campos permitidos por endpoint |
| B6 | Privacidade | E-mail do admin registrado em log na subida | `AdministradorInicial.java:60` | Registrar só o id |
| B7 | Privacidade | `ResponsavelResponse.usuarioId` (id interno de funcionário) é exposto ao PACIENTE. Os campos de motivo são texto livre e podem conter dado clínico | DTOs de consulta e histórico | Omitir para o PACIENTE; orientar o preenchimento |
| B8 | Segurança | `@Size(max=72)` conta caracteres, não bytes; uma senha multibyte pode passar de 72 bytes no BCrypt. *Hipótese:* pode virar 500 | `UsuarioRequest.java:17` | Validar o tamanho em bytes UTF-8 |
| B9 | Segurança | GET `/api/documentos-legais/{id}` vale para qualquer autenticado e possivelmente inclui rascunhos. *Hipótese* | `SecurityConfig` / `DocumentoLegalController` | Confirmar a intenção; restringir rascunhos ao ADMIN |
| B10 | Regras | Reagendamento não exige os aceites vigentes, ao contrário do agendamento | `ReagendamentoService.java:66-104` × `ConsultaService.java:91` | Decidir e documentar |
| B11 | Regras | Políticas diferentes para mudanças de agenda: o bloqueio recusa com 409, enquanto agenda semanal e feriado apenas listam as consultas afetadas | `BloqueioAgendaService.java:65`, `DisponibilidadeService.java:50` | Uniformizar ou documentar explicitamente |
| B12 | Banco | O CHECK do histórico valida pares de valores, não o grafo de transições; escrita fora do serviço pode gravar `AGUARDANDO → FINALIZADO` | V7:59-62 | Listar os pares permitidos no CHECK ou usar uma trigger `OLD→NEW` |
| B13 | Testes | Teste dependente do relógio real com `Thread.sleep` (vigência em "agora + 3 s"), instável em CI lento. Integrações usam o relógio real | `DocumentosLegaisIntegrationTest.java:196-212, 258-262` | Bean `Clock` controlável nos testes de integração |
| B14 | Manutenção | Sem limpeza da tabela `sessoes`. `existsBy...IgnoreCase` usa `upper()` e não aproveita os índices UNIQUE. CRM não normalizado. Listagem de documentos legais devolve o conteúdo completo (até 100 mil caracteres × 100 itens). `argLine` do surefire sem `@{argLine}`. Imagens Docker sem digest e sem `HEALTHCHECK`. Sem scanner de dependências | diversos | Tratar como débito técnico |

---

## 5. Itens verificados e corretos

- **Integridade transacional.**
  - Agendamento, reagendamento, bloqueio, férias, agenda semanal e remoção travam o médico com `FOR UPDATE`.
  - A ordem dos locks é estável (médico → paciente → consulta → advisory lock); não foi encontrado ciclo.
  - Os feriados usam advisory lock compartilhado/exclusivo (`TravaDosFeriados`).
  - Deadlock e `lock_timeout` viram 409, e `statement_timeout` vira 503.
- **Concorrência na fila.**
  - Dois check-ins simultâneos resultam em 409 (lock + `uk_atendimentos_consulta`).
  - `chamar-proximo` usa `FOR UPDATE ... SKIP LOCKED`.
  - Há `@Version` em `Consulta` e `Atendimento`.
- **Check-in × cancelamento/reagendamento.** Os prazos não se cruzam: cancelar e reagendar só até 2 h antes, check-in a partir de 1 h antes. Os prazos são checados depois do lock.
- **Defesa em profundidade no banco.**
  - Exclusion constraints GiST (V2/V6).
  - Índice parcial "um em atendimento".
  - FK composta consulta–médico.
  - CHECK de marcas de tempo por status.
  - Histórico imutável por trigger (UPDATE, DELETE e TRUNCATE).
- **Autorização.**
  - `anyRequest().denyAll()` no fim do `SecurityConfig`.
  - Checagem de dono nos services: recurso de outra pessoa dá 404, operação proibida dá 403.
  - Filtro forçado para MÉDICO e PACIENTE na listagem de consultas.
  - Não foi encontrado IDOR direto. Há testes negativos (`AutorizacaoIntegrationTest`, `AutorizacaoPorPapelControllerTest`).
- **Tokens.**
  - HS256 fixado, emissor validado, access token de 15 min.
  - Sessão consultada a cada requisição, então logout e desativação valem na hora.
  - Refresh opaco (32 bytes de `SecureRandom`), guardado como SHA-256, rotacionado sob lock, com revogação ao detectar reuso.
  - Senhas em BCrypt, com CHECK no banco contra texto puro.
  - Login com mensagem única e hash fictício, o que evita enumeração.
- **Configuração.**
  - A aplicação não sobe sem `APP_JWT_SECRET`.
  - Actuator expõe só health e info; `open-in-view: false`; sem `show-sql`.
  - Erros no formato RFC 9457, sem stack trace.
  - Dockerfile com usuário não-root; `.env` no `.gitignore`.
- **Relógio.** `Clock` injetado em UTC, `hibernate.jdbc.time_zone: UTC` e casts explícitos para `timestamptz`.
- **Performance de mapeamento.** Relacionamentos LAZY, `@EntityGraph` e `join fetch` nas listagens, `max-page-size: 100` e desempate por `id`. Não foi encontrado N+1.

## 6. Ordem sugerida de correção

1. **A1 + M1:** ligar `sid` ao `sub`, carregar papel e vínculos do banco e recusar valores de exemplo na subida.
2. **A2:** rate limit e bloqueio progressivo no login.
3. **A3:** visibilidade e política de fechamento de atendimentos pendentes.
4. **M2:** compose sem senha fixa e porta só em `127.0.0.1`.
5. **M7, M8, M9 + B1/B2:** decisões de regra da fila, seguidas da correção da doc. Se houver mudança de transição, criar uma migration V8.
6. **M3, M4, M12:** prazo absoluto de sessão, troca de senha e testes de expiração com `Clock`.
7. **M5, M6:** autoria do aceite e auditoria de leitura de dados pessoais.
8. **M10, M11** e os itens de Baixa como débito técnico.

Cada correção deve vir acompanhada de testes negativos: token com papel forjado, sessão de outro usuário, excesso de tentativas de login, sessão além do prazo absoluto e atendimento pendente de outro dia.
