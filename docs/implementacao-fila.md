# NH-06 — Check-in e fila de atendimento

Registro de progresso do módulo. Sem commit e sem push: as mudanças ficam na branch `feature/autenticacao-jwt`.

## Situação

| Item | Status |
|------|--------|
| Migration `V7__atendimentos_e_fila.sql` | Concluída |
| Domínio (`StatusAtendimento`, `Atendimento`, `HistoricoStatusAtendimento`) | Concluído |
| Repositórios, `AtendimentoService`, `AtendimentoController` | Concluídos |
| Permissões (`SecurityConfig`, `UsuarioLogado`) e erros (`GlobalExceptionHandler`) | Concluídos |
| Swagger (`@Tag`, `@Operation`, `@Schema`) | Concluído |
| README | Atualizado |
| Testes unitários, web, integração e concorrência | Concluídos |
| `mvn clean verify` | Ver "Resultado da verificação" |

## Requisitos e onde estão

| Requisito | Implementação |
|-----------|---------------|
| Check-in pela recepção | `POST /api/consultas/{id}/check-in` (ADMIN, RECEPCAO), na janela da consulta |
| Fila por médico e dia | `GET /api/medicos/{id}/fila?data=&incluirEncerrados=&incluirAgendados=`, no fuso da aplicação |
| Chamar o próximo | `POST /api/medicos/{id}/fila/chamar-proximo?data=`: chama o primeiro `AGUARDANDO` (consulta mais cedo, depois check-in mais antigo); fila vazia → 422 |
| Início e término | `POST /api/atendimentos/{id}/iniciar` e `/finalizar` |
| Ausência e cancelamento | `POST /api/atendimentos/{id}/nao-compareceu` e `/cancelar` (motivo obrigatório) |
| Tempo de espera e duração | `tempoEsperaMinutos` e `duracaoMinutos` na resposta, calculados com o `Clock` |
| Transições inválidas | `StatusAtendimento.podeIrPara` → 422; check da V7 no histórico |
| Check-in duplicado | `uk_atendimentos_consulta` + lock na consulta → 409 |
| Um atendimento por vez por médico | Índice parcial `uk_atendimentos_medico_em_atendimento` + lock → 409 |
| Histórico e responsáveis | `atendimentos_historico_status` (quem, papel, quando, de → para); trigger bloqueia UPDATE/DELETE/TRUNCATE |
| Permissões | Paciente não acessa; médico só a própria fila; recepção e admin acessam tudo |

## Estados

`AGENDADO` → `AGUARDANDO` → `CHAMADO` → `EM_ATENDIMENTO` → `FINALIZADO`, com `CANCELADO` e `NAO_COMPARECEU`
como saídas antes do início (o `CHAMADO` não volta para `AGUARDANDO`).

## Decisões

- `AGENDADO` não é gravado em `atendimentos`: é a consulta agendada ainda sem check-in. Aparece na fila com
  `incluirAgendados=true` (sem `id`) e no histórico como status anterior do check-in.
- "Chamar o próximo" usa `FOR UPDATE SKIP LOCKED`, então chamadas simultâneas chamam pacientes diferentes.
- Os tempos são calculados na resposta, sem coluna nova, e nunca são negativos.
- Na V7, a constraint `uk_consultas_id_medico` garante que o médico do atendimento é o mesmo da consulta.

## Arquivos

Novos: V7, `Atendimento*`, `StatusAtendimento`, `HistoricoStatusAtendimento*`, `FilaResponse`,
`CancelarAtendimentoRequest`, os testes `Atendimento*Test`/`StatusAtendimentoTest` e este documento.
Alterados: `README.md`, `SecurityConfig`, `UsuarioLogado`, `GlobalExceptionHandler`, `AutorizacaoPorPapelControllerTest`.

## Resultado da verificação

Baseline antes do módulo: 509 testes aprovados.
