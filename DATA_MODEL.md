# DATA_MODEL — Modelo persistente

## Estado atual e escopo do diagrama

**Há um schema de pedidos implementado por JDBC/Flyway.** V1–V2 criam tenant, associação, configuração, faixas, pedidos, itens, histórico e intenções de custódia; V3 adiciona catálogo `product` e FK composta a `order_item`. O modelo abaixo ainda contém propostas conceituais que não foram implementadas; consulte [docs/architecture/DATA_MODEL.md](./docs/architecture/DATA_MODEL.md) para o estado detalhado. Não há entidades JPA nem RLS.

O ERD abaixo é exclusivamente uma proposta `[Planejado]` para discussão; seus tipos, cardinalidades e regras precisam ser aprovados antes da primeira migration.

## ERD proposto

```mermaid
erDiagram
    TENANT ||--o{ CATALOG_ITEM : owns
    TENANT ||--o{ ORDERS : scopes
    TENANT ||--o{ IDEMPOTENCY_RECORD : scopes
    ORDERS ||--|{ ORDER_ITEM : contains
    CATALOG_ITEM o|--o{ ORDER_ITEM : snapshot_source
    ORDERS ||--o{ ORDER_EVENT : records
    ORDERS ||--o{ ESCROW : may_have
    ESCROW ||--o{ ESCROW_EVENT : records

    TENANT {
        uuid id PK
        string slug UK
        string name
        string status
        jsonb config
    }
    CATALOG_ITEM {
        uuid id PK
        uuid tenant_id FK
        string code
        string description
        numeric unit_price
        string currency
        boolean active
    }
    ORDERS {
        uuid id PK
        uuid tenant_id FK
        string order_code
        string requester_ref
        string status
        string currency
        numeric subtotal
        numeric total
        integer version
        timestamp created_at
        timestamp updated_at
    }
    ORDER_ITEM {
        uuid id PK
        uuid order_id FK
        uuid catalog_item_id FK
        string item_code_snapshot
        string description_snapshot
        integer quantity
        numeric unit_price
        numeric subtotal
    }
    ORDER_EVENT {
        uuid id PK
        uuid order_id FK
        string from_status
        string to_status
        string actor_ref
        string reason
        timestamp occurred_at
    }
    ESCROW {
        uuid id PK
        uuid order_id FK
        string provider_ref
        string status
        numeric amount
        string currency
        integer version
        timestamp created_at
        timestamp updated_at
    }
    ESCROW_EVENT {
        uuid id PK
        uuid escrow_id FK
        string event_type
        string actor_ref
        string provider_event_ref
        string reason
        timestamp occurred_at
    }
    IDEMPOTENCY_RECORD {
        uuid id PK
        uuid tenant_id FK
        string operation
        string key
        string payload_hash
        string result_ref
        timestamp expires_at
    }
```

`ESCROW`, `ESCROW_EVENT` e requisitos de relacionamento financeiro são propostas novas; não aparecem em migrations (não existentes) nem no código. Nomes físicos e campos são provisórios.

## Tabelas e integridade propostas

Todas as linhas abaixo são `[Planejado]`.

| Tabela | Finalidade e relações | Chaves, restrições e índices iniciais |
| --- | --- | --- |
| `tenant` | Raiz de organização e configuração white-label versionada. | `id` UUID PK; `slug` único. Definir formato/versão de `config` e estados suportados. |
| `catalog_item` | Item de catálogo, preço corrente e disponibilidade de um tenant. | PK UUID; FK ao tenant; `UNIQUE (tenant_id, code)`; preço não negativo; índices conforme busca real. |
| `orders` | Pedido, estado, referência opaca do solicitante, totais e controle otimista. | PK UUID; FK ao tenant; `UNIQUE (tenant_id, order_code)`; índice `(tenant_id, status, created_at DESC)`; `version` monotônica; moeda e valores validados. |
| `order_item` | Itens do pedido com snapshot histórico de descrição/código/preço. | PK UUID; FK ao pedido; quantidade positiva; valores `NUMERIC`; referência ao catálogo opcional conforme política de exclusão. Nunca recalcular pedidos antigos a partir do catálogo atual. |
| `order_event` | Histórico append-only de criação e transições do pedido. | PK UUID; FK ao pedido; índice `(order_id, occurred_at)`; sem update/delete pela role da aplicação. |
| `escrow` | Agregado de custódia no domínio, ligado ao pedido e a referência externa. Não é ledger contábil nem prova de saldo. | PK UUID; FK ao pedido; valor/moeda imutáveis para a instrução; controle de versão. Unicidade/quantidade por pedido dependem de retries, pagamentos parciais e provedor. |
| `escrow_event` | Auditoria append-only de comandos, confirmações, falhas e reconciliações financeiras. | PK UUID; FK ao escrow; referência externa idempotente quando disponível; nunca persistir número/CVV de cartão ou credenciais. |
| `idempotency_record` | Deduplicação por tenant, operação e chave, associada a hash do payload e resultado. | PK UUID; unicidade proposta `(tenant_id, operation, key)`; política de expiração/retention pendente. |

Tipos de ID, escala decimal, comprimentos, timestamp/time zone, enumeração de status, códigos públicos, delete policy e restrições cruzadas devem ser definidos em migration revisada. Valores monetários usam decimal exato (`NUMERIC`), não ponto flutuante. Em transição, atualizar o agregado e inserir evento na mesma transação. Chaves idempotentes reutilizadas com payload diferente devem conflitar.

## Isolamento por tenant

Isolamento efetivo não existe hoje, pois nem tenant nem tabelas existem. Proposta:

1. Derivar `tenant_id` da identidade/domínio autenticado, nunca confiar isoladamente em header ou corpo enviado pelo cliente.
2. Filtrar todas as consultas e comandos por tenant; autorizar também o vínculo do ator com o tenant.
3. Usar chaves estrangeiras compostas com `tenant_id` quando necessário para impedir relações cruzadas, e revisar cada caminho de leitura/escrita.
4. Avaliar PostgreSQL Row-Level Security (RLS) como defesa em profundidade; definir como o contexto de tenant é configurado e limpo por conexão/transação no pool. RLS não substitui autorização de aplicação.
5. Role de runtime não é proprietária das tabelas e não pode contornar políticas; role de migration é separada e controlada.

RLS não pode ser declarada ativa até existirem schema, autenticação confiável, políticas testadas e role de aplicação adequada. Inclusão de `tenant_id` direto em cada tabela ou herança via relação, bem como política de suporte multi-tenant, precisam de validação.

## Questões para aprovar antes da primeira migration

- O tenant terá JSONB único versionado ou tabelas separadas de branding/política?
- Um pedido permite mais de uma tentativa, pagamento parcial, múltiplas moedas ou múltiplos escrows?
- Qual provedor, identificador externo, fluxo de captura, release, reembolso, disputa e reconciliação?
- Qual modelo de ator/auditoria e quais dados pessoais são realmente necessários?
- Haverá retenção/expurgo de pedidos e eventos? Quais exceções legais?
- Qual estratégia de RLS/contexto seguro com pool de conexões e migração de dados?
- Como gerar código público e garantir unicidade sob concorrência?
