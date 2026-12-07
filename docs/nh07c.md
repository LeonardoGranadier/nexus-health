# NH-07C — Auditoria e privacidade de dados

Baseline confirmada no computador do Leonardo: 661 testes, zero falhas/erros/pulados,
BUILD SUCCESS em 06/12/2026. V1–V9 preservadas; nova migration V10.

## Regras aprovadas

- ADMIN/RECEPCAO recebem CPF, e-mail e telefone mascarados no cadastro, detalhe e listagem.
- Para dados completos, POST /api/pacientes/{id}/dados-completos com motivo obrigatório:
  CONFERENCIA_CADASTRAL, SOLICITACAO_PACIENTE, CORRECAO_CADASTRAL ou ATENDIMENTO.
- O paciente lê seus próprios dados completos, e o médico permanece restrito aos resumos das suas consultas e filas.
- Auditoria é somente inserção. Auditoria paginada por paciente, só ADMIN, ordenada por data e id decrescentes.
- PUT /api/pacientes/{id} atualiza nome, e-mail de contato, telefone e nascimento; não muda CPF nem conta do usuário.
  A alteração guarda apenas os nomes dos campos modificados, não seus valores.
- Aceites novos têm autor e modalidade PROPRIO (o próprio paciente) ou ASSISTIDO (equipe).
  O registro assistido identifica quem o realizou, não comprova sozinho a manifestação de vontade.
  Registros anteriores mantêm autoria desconhecida; a idempotência preserva autor, hash e data.

## Escopo técnico

V10 adiciona colunas de autoria e trigger de inserção aos aceites e cria a tabela auditoria_pacientes,
com constraints, índices e triggers contra UPDATE, DELETE e TRUNCATE. Eventos de leitura bem-sucedida
e atualização são persistidos na transação antes da resposta. Operações rejeitadas não são incluídas nessa
trilha; ações administrativas não ligadas a pacientes (por exemplo, criação de usuários e documentos)
seguem com os mecanismos existentes. Não há armazenamento de senha, token, texto livre de justificativa
ou cópias de CPF, e-mail, telefone, nome ou data de nascimento no log.

As respostas de atendimento e consulta mantêm os resumos existentes. Seus históricos de transição já identificam
o responsável. Leituras de consulta, histórico de horários, atendimento, histórico de status e fila são auditadas.
Por lista, registra os pacientes efetivamente retornados; na fila deduplica o paciente na mesma resposta.

## Testes e verificação

Novos testes cobrem mascaramento, leitura justificada, acesso do próprio paciente, autoria assistida/própria,
idempotência, atualização de cadastro e imutabilidade da trilha. Testes anteriores adaptados ao contrato.
Tentativa de mvn clean verify neste ambiente: não executada (mvn: command not found).
Executar o comando no ambiente Java 21/Maven para verificar a nova suíte e as migrations.

Verificação no computador do Leonardo em 06/12/2026 às 19:43: 667 testes, zero falhas, erros ou pulados,
BUILD SUCCESS (1min46s).

Não constitui certificação de conformidade integral com a LGPD; retenção, política de acesso e operação
em produção necessitam avaliação própria. Nenhum commit/push.
