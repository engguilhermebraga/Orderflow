# Arquitetura de dados

## Modelo relacional proposto

O modelo mantém o núcleo transacional relacional e usa `tenant_id` para delimitar a organização white-label. A autenticação/identidade que fornecerá esse contexto ainda não foi escolhida; um identificador recebido do cliente, sem autenticação, não é uma fronteira de segurança.

| Tabela | Campos e relações principais |
| --- | --- |
| `tenant` | `id` UUID PK, `slug` único, nome, estado e configuração de marca/política. Configuração flexível pode usar JSONB versionado, sem deslocar para JSON os dados transacionais. |
| `catalog_item` | `id` UUID PK, `tenant_id` FK, código, descrição, preço vigente, moeda e disponibilidade. Código único dentro da organização. |
| `orders` | `id` UUID PK, `tenant_id` FK, código, referência do solicitante, estado, moeda, subtotal/total, observações, `version` e timestamps. |
| `order_item` | `id` UUID PK, `order_id` FK, referência/código do catálogo e snapshot de descrição, quantidade, preço unitário e subtotal. |
| `order_event` | `id` UUID PK, `order_id` FK, estados anterior/novo, motivo, referência do ator/origem e `occurred_at`; inserção append-only. |
| `idempotency_record` | Chave, organização/escopo da operação, hash do pedido e referência/resultado persistido, com unicidade no escopo definido. Retenção a definir. |

Os tipos exatos, escala monetária, estratégia de geração do código público, retenção da chave de idempotência e formato/versionamento da política precisam ser fixados antes da primeira migration. Valores monetários devem usar `NUMERIC` com precisão/escala definidas, nunca ponto flutuante. Quantidades e valores unitários devem ter restrições de domínio e de banco coerentes.

## Chaves e índices

- PKs UUID para relações internas; código público do pedido único por organização.
- FK de todo registro operacional à organização, diretamente ou por relação verificável.
- Unicidade de `catalog_item(tenant_id, code)` e `orders(tenant_id, order_code)`.
- Índice de fila em `orders(tenant_id, status, created_at DESC)`.
- Índices em `order_item(order_id)` e `order_event(order_id, occurred_at)`.
- Unicidade da chave de idempotência por organização, operação e chave fornecida.
- Restrições para status conhecido, quantidades positivas, preços/totais não negativos e timestamps válidos.

Índices devem ser confirmados com consultas reais; evitar índices redundantes ou índices isolados em campos de baixa seletividade sem evidência.

## Transações e concorrência

- Criação do pedido, itens, cálculo persistido e evento inicial formam uma única transação.
- Transição valida estado atual e política, atualiza pedido e insere evento na mesma transação.
- Usar controle otimista por `version` ou atualização condicional de estado/versão; conflito concorrente deve resultar em resposta explícita e sem perder evento.
- Requisições repetidas com a mesma chave de idempotência e payload equivalente retornam o resultado original; reutilização com payload diferente é conflito.
- Não chamar integrações externas dentro de uma transação do banco. Outbox e entrega de eventos ficam para uma fase posterior, se integrações forem aprovadas.
- Migrations Flyway são versionadas e append-only depois de aplicadas em ambientes compartilhados.

## Segurança

- Usar papéis distintos para migração/administração, aplicação e MCP; aplicação e MCP devem ter privilégios mínimos.
- A configuração MCP proposta inicia DBHub em stdio e permite somente `search_objects`, sem ferramenta de execução SQL. A conexão vem de `ORDERFLOW_MCP_DSN`; o arquivo compartilhado não contém credenciais.
- O modo somente leitura do agente é defesa em profundidade, não substitui permissões do usuário PostgreSQL. Não apontar o MCP para uma conta administrativa.
- Obter organização do contexto autenticado quando houver identidade; filtrar e validar `tenant_id` em toda leitura e escrita.
- Não registrar segredos, tokens, dados de pagamento ou dados pessoais desnecessários em logs/eventos.
- Validar entradas na aplicação, parametrizar SQL e não retornar mensagens internas, SQL ou credenciais em erros HTTP.
- O Compose vincula a porta do PostgreSQL ao loopback. Não expor a configuração de desenvolvimento como ambiente de produção.
