# ADR-0002 — Controle de concorrência em agendamentos

## Status

Implementado — estratégia validada com testes de integração H2 e PostgreSQL 17 descartável.

## Data

2026-12-03

## Contexto

O fluxo planejado permite que vários clientes disputem capacidade limitada na mesma faixa de horário. Uma consulta seguida de uma inserção sem coordenação permite que duas transações observem a última vaga livre e ambas criem pedidos, causando overbooking.

Os documentos raiz [ARCHITECTURE.md](../../ARCHITECTURE.md) e [DATA_MODEL.md](../../DATA_MODEL.md) não registram uma implementação de agendamento; o desenho detalhado planejado em [docs/architecture/ARCHITECTURE.md](../architecture/ARCHITECTURE.md) e [docs/architecture/DATA_MODEL.md](../architecture/DATA_MODEL.md) propõe a reserva de capacidade no banco. O modelo detalhado propõe `availability_slot` com `capacity`, `reserved_count` e `version`, e `orders` com versão otimista. A arquitetura detalhada exige que a reserva, o pedido, os itens-snapshot e o evento inicial sejam atômicos. Esses objetos ainda não existem em migrations ou código.

## Opções Consideradas

1. **Atualização condicional atômica do contador:** incrementar `reserved_count` somente quando o slot está ativo e `reserved_count < capacity`; o próprio banco arbitra a última vaga.
2. **Lock pessimista da faixa:** bloquear a linha com `SELECT ... FOR UPDATE`, verificar capacidade e depois incrementar/gravar.
3. **Contagem de pedidos sem sincronização:** consultar pedidos ativos e inserir; simples, mas sujeita a corrida.
4. **Isolamento `SERIALIZABLE` para todas as operações:** oferece serialização ampla, mas aumenta contenção e exige tratar abortos/retries em operações não relacionadas.

## Decisão

Adotar a **atualização condicional atômica de `availability_slot.reserved_count`** como mecanismo padrão para reservar novas vagas. A implementação sincroniza a criação tardia de uma linha de slot com `SELECT id FROM company WHERE id = :companyId FOR UPDATE`, verifica novamente a existência e então cria a faixa com capacidade da configuração ativa. Esse lock é usado somente quando ainda não existe linha da faixa; reservas de faixas existentes são arbitradas pela atualização condicional. O comando de reserva:

1. Executar dentro de uma transação PostgreSQL e incluir o escopo do tenant.
2. Incrementar o contador somente se a faixa não estiver bloqueada por `availability_block` e ainda tiver capacidade (`reserved_count < capacity`).
3. Considerar aceita a reserva somente quando exatamente uma linha for atualizada. Zero linhas significa que a reserva não foi obtida; responder `409 Conflict` com erro de domínio, sem criar pedido parcial.
4. Gravar pedido `PENDENTE`, itens-snapshot e evento inicial na mesma transação. Qualquer falha posterior reverte também o incremento.
5. Usar versão otimista do pedido para alterações e transições concorrentes. Cancelamento libera capacidade uma única vez na mesma transação que muda estado e registra evento.
6. Ao remarcar, reservar a nova faixa antes de liberar a antiga dentro da mesma transação. Se a nova reserva falhar, rollback preserva pedido e reserva originais.

`reserved_count` é a fonte transacional da decisão de capacidade; não contar pedidos ativos em paralelo para decidir a última vaga. A aplicação deve restringir DML direto que contorne o caso de uso e prever reconciliação/alerta de divergência. Não usar `SERIALIZABLE` global como substituto para a operação atômica.

Políticas de redução de capacidade quando já há reservas e a unidade da capacidade continuam pendentes de validação de produto; este ADR não autoriza cancelamentos automáticos. Lock pessimista poderá ser adotado para outra operação que exija leitura-modificação em múltiplas linhas, mas não será combinado como mecanismo concorrente para a reserva simples sem justificativa e revisão.

## Consequências Positivas

- O banco arbitra concorrência no ponto de escrita e apenas uma transação pode consumir a última vaga.
- A criação e a reserva são tudo-ou-nada; rollback evita pedido sem capacidade ou capacidade sem pedido confirmado.
- O conflito é localizado na faixa disputada, sem serializar todas as operações do sistema.
- A versão otimista evita que alteração concorrente sobrescreva confirmação, cancelamento ou outra mudança de pedido.

## Consequências Negativas

- O contador é uma projeção e pode divergir se houver escrita fora do protocolo; são necessários privilégios restritos, transações consistentes e reconciliação.
- A implementação depende de uma operação condicional corretamente suportada pelo banco/adaptador e de testes de concorrência no PostgreSQL real.
- Clientes concorrentes podem receber `409` e precisar atualizar disponibilidade; não há fila de espera definida.
- A política de ocupação em redução de capacidade, expiração de `PENDENTE` e unidade da capacidade precisa ser resolvida antes da migration e dos testes de aceitação finais.
