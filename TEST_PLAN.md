# TEST_PLAN — Estratégia de qualidade

## Estado atual

Há testes de domínio, aplicação, API, criação de pedidos, IDOR e disputa concorrente da última vaga. `./mvnw test` usa H2 em memória e não requer PostgreSQL. As migrations V1–V3 precisam ser executadas pelo Flyway em PostgreSQL antes de considerar validada a instalação/upgrade do schema; testes H2 não substituem essa verificação nem a confirmação de concorrência no banco-alvo.

## Pirâmide proposta

1. **Unitários de domínio (base):** transições, políticas, cálculos decimais, cancelamento e invariantes do agregado sem Spring/DB.
2. **Integração (meio):** testes HTTP e JDBC com H2 para a fatia atual; validar migration, constraints e concorrência em PostgreSQL antes de produção.
3. **API e segurança:** testes HTTP de validação, DTOs, autorização, IDOR, erros sanitizados, headers e rate limit.
4. **Regressão/contrato:** cenários críticos de ponta a ponta e compatibilidade de DTOs/adapters; nenhuma chamada financeira real em teste comum.

Evitar depender de ordem de execução, serviços externos ou valores de produção. Preferir fixtures sintéticas e credenciais efêmeras.

## Cenários obrigatórios

### Implementados na fatia de pedidos

- Unitários cobrem a matriz de transições, saltos inválidos, estados terminais, papel do ator, motivo e limite exato do prazo de cancelamento.
- A aplicação solicita liberação de custódia ao concluir e estorno ao cancelar, além de liberar capacidade; o teste verifica essas intenções, não movimento de fundos.
- Testes HTTP verificam paginação/filtro de status/período, isolamento entre clientes e tenants, cancelamento fora do prazo sem efeitos colaterais, histórico e intenções.
- Criação usa preço do catálogo, persiste snapshots e evento inicial, e consulta de detalhe oculta pedidos de outro cliente com `404`.
- Duas chamadas simultâneas à última vaga produzem exatamente um `201` e um `409`, sem pedido/evento parcial; repetir este cenário em PostgreSQL é obrigatório antes do deploy.
- O período `from`/`to` da listagem filtra `scheduledStartAt` no intervalo `[from, to)`.

### Ainda planejados

#### Pedido

- Falha em item/evento/commit não deixa gravação parcial.
- Repetição idempotente com payload igual retorna o resultado anterior; mesma chave com payload diferente conflita.
- Endpoint de histórico detalhado respeita tenant/dono e paginação.
- Código público e versão não colidem sob concorrência.

#### Estado, cancelamento e estorno

- Revisar a matriz completa com todos os papéis e exceções operacionais da produção.
- Estado terminal não reabre; cancelamento em estados ativos exige motivo e política configurada.
- Dois comandos com mesma versão concorrentes produzem um vencedor e um conflito, sem perder eventos.
- Cancelar antes de capturar invalida a intenção; após captura exige estorno; após release usa ação compensatória, não reverte histórico.

#### Custódia e integração

- Confirmação de pagamento só é aceita por webhook autenticado ou reconciliação autorizada; callback do browser não muda estado financeiro.
- Webhook duplicado, fora de ordem, replay ou assinatura inválida não duplica nem altera movimento.
- As intenções internas são idempotentes por pedido/ação; retry de funding/release/refund e prevenção de dupla movimentação exigem integração financeira futura.
- Timeout/resposta ambígua do provedor permanece reconciliável e não é tratado como sucesso nem como falha definitiva.
- Disputa bloqueia liberação automática; estado, referência externa e ator/origem são auditáveis.
- Nenhum teste/processo registra PAN, CVV, segredo, access token ou payload sensível.

#### Autorização e IDOR

- Usuário de tenant A não lê, altera, lista, cancela nem obtém eventos/escrow de tenant B, mesmo conhecendo UUID.
- Comprador não executa transição operacional nem libera/estorna fundos.
- Operador não administra branding/tenant nem executa ação financeira fora da alçada.
- Admin respeita tenant; privilégio de suporte cross-tenant exige autorização explícita e auditoria.
- Identidade/tenant informados no body/header não sobrescrevem o contexto autenticado.

#### Operação e segurança

- Erros de validação, autorização, conflito e falha inesperada usam envelope estável e não retornam stack trace/SQL/segredo.
- Rate limit gera `429` e limites de webhook/admin são testados separadamente.
- Uploads não suportados são rejeitados; se adicionados, cobrir tamanho, MIME real, extensão, malware e armazenamento isolado.
- Testes de migrations confirmam instalação limpa e upgrade suportado; RLS é testada com a role real da aplicação se adotada.

## Critérios de conclusão antes de PR

- Testes focados novos passam; migration é validada em banco PostgreSQL limpo e em upgrade suportado.
- Toda regra de transição/escrow está coberta por caminho positivo, negativo e retry/concorrência pertinente.
- Cenários de isolamento/IDOR cobrem leitura e escrita em IDs cross-tenant.
- Contratos/DTOs e documentos são atualizados; não há entidades expostas diretamente.
- Nenhum segredo/dado real foi introduzido; logs/erros são revisados quanto a vazamento.
- Migration nova foi testada em banco vazio e upgrade; migration aplicada não foi editada.
- Evidências, limitações e dependências de serviços externos são registradas no PR. Nenhum deploy financeiro é aprovado sem validação jurídica/operacional e teste de reconciliação.
