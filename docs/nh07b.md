# NH-07B — Consistência da fila e agendamento

Baseline informada: 659 testes aprovados em teste-17 (06/12/2026).

## Decisões

- Um único paciente CHAMADO ou EM_ATENDIMENTO por médico, inclusive entre dias.
- Não encerrar automaticamente os atendimentos pendentes. A fila exibe pendentes anteriores separadamente;
  a equipe usa as ações existentes para recuperação e mantém o histórico.
- Cancelamento operacional de atendimento cancela também a consulta na mesma transação, com motivo e responsável.
  FINALIZADO e NAO_COMPARECEU preservam a consulta como reserva histórica; o desfecho é o estado do atendimento.
- Grade :00/:30 no fuso da aplicação para novos agendamentos e reagendamentos.
  Consultas antigas fora da grade não são alteradas.
- Feriados consideram sobreposição de intervalos semiabertos, incluindo histórico que cruza meia-noite.

## Entrega

V1–V8 não alteradas. A V9 cria o índice único parcial de ocupação e um índice de pendências.
Se existirem múltiplos chamados/atendimentos para um médico antes da atualização, a V9 falhará
sem alterar os dados. Regularize manualmente as pendências pela versão anterior e tente novamente.

Fila ordenada por início, check-in e desempate por identificadores. O novo campo
`pendentesAnteriores` não modifica o contador nem a posição da fila do dia.
Foram ajustados os testes que esperavam múltiplas chamadas, grade deslocada ou segundos fracionários,
e incluído teste de recuperação manual de dia anterior.

## Verificação

`mvn clean verify` foi tentado neste ambiente, mas não executou: Maven não instalado
(`mvn: command not found`). Não há resultado novo de compilação ou da suíte.
Executar no ambiente original, com Java 21 e Maven, antes de considerar a issue homologada.
Primeira execução no computador do Leonardo (06/12/2026): 661 testes, 3 falhas, 0 erros, 0 pulados.
As falhas foram identificadas em fixtures anteriores à grade: disputa concorrente com minutos deslocados
e dois cenários de prazo com minuto dependente do relógio. Ajustados somente os três testes,
preservando as verificações de conflito e do prazo de duas horas.
Segunda execução local em 06/12/2026 às 19:22: 661 testes, zero falhas, erros ou pulados, BUILD SUCCESS.
Nenhum commit ou push.
