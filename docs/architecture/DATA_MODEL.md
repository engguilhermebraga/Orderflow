# DATA_MODEL — Modelo persistente do Orderflow

## 1. Escopo e estado no repositório

Este documento define o modelo persistente coerente com [SPEC.md](../../SPEC.md) e [ARCHITECTURE.md](./ARCHITECTURE.md). As migrations V1 e V2 criam tenant, associação, configuração, faixa, pedido, itens, histórico e intenções de custódia; a migration V3 adiciona o catálogo `product` e sua FK composta em `order_item`. A implementação usa JDBC; não há entidades JPA para esses registros.

O documento [DATA_MODEL.md](../../DATA_MODEL.md) da raiz e [docs/02-arquitetura-dados.md](../02-arquitetura-dados.md) continuam sendo propostas complementares. O schema aplicado pela migration V1 é intencionalmente menor que o modelo conceitual completo.

`docs/product/PRODUCT_BRIEF.md` não foi encontrado. O `SPEC.md` disponível define tenant, catálogo, faixas e pedidos; não inclui categorias de produto nem controle de estoque por item como requisito confirmado. A migration registra intenções de custódia, mas não modela pagamento, escrow com provedor ou fundos.

## 2. Convenções propostas

- **Identificadores:** adapters geram UUIDs; as migrations atuais não configuram default `gen_random_uuid()`. Geração pelo banco continua apenas como alternativa para tabelas futuras.
- **Nomes físicos:** inglês em `snake_case`. `app_user` é usado em vez de `user` para evitar palavra reservada SQL; `orders` evita `order`.
- **Escopo multi-tenant:** toda tabela pertencente a empresa inclui `company_id`; FKs compostas devem impedir relações entre tenants.
- **Tipos:** PostgreSQL é a plataforma declarada pelo projeto. Tipos apresentados têm equivalentes SQL comuns; diferenças de sintaxe (por exemplo, `JSONB`, índices parciais e `TIMESTAMPTZ`) devem ser tratadas na migration PostgreSQL.
- **Valores monetários:** o schema atual usa `NUMERIC(19,4)`. Regra de arredondamento, precisão por moeda, impostos e descontos ainda precisam ser validados antes de ampliar o cálculo.
- **Exclusão:** preservar pedidos, histórico e registros financeiros. Preferir desativação/arquivamento (`status`) a exclusão física; FKs abaixo usam `ON DELETE RESTRICT`, salvo indicação diferente.
- **Estados de pedido:** persistir os valores definidos pelo contrato funcional: `PENDENTE`, `CONFIRMADO`, `EM_PREPARACAO`, `CONCLUIDO` e `CANCELADO`.
- **Custódia:** `custody_action` é um registro operacional de intenção, não um ledger, pagamento ou prova de movimentação de fundos. Integração financeira permanece futura.

## 3. Diagrama Entidade-Relacionamento

O diagrama inclui entidades implementadas pelas migrations V1–V3, extensões condicionais e a extensão financeira futura. A relação com `APP_USER` é conceitual: essa tabela e sua FK não existem nas migrations atuais. `AVAILABILITY_BLOCK` registra bloqueios/feriados na V2. `AVAILABILITY_EVENT` permanece uma proposta para auditoria de alterações de slots; criação de bloqueio e publicação de configuração já guardam ator, instante e motivo na própria linha. `PRODUCT_INVENTORY`, `CATEGORY`, `PAYMENT`, `ESCROW` e `PAYMENT_EVENT` não fazem parte das migrations atuais.

```mermaid
erDiagram
    COMPANY ||--o{ COMPANY_MEMBER : has
    APP_USER ||--o{ COMPANY_MEMBER : joins
    COMPANY ||--o{ CATEGORY : owns
    COMPANY ||--o{ PRODUCT : owns
    CATEGORY o|--o{ PRODUCT : classifies
    PRODUCT ||--o| PRODUCT_INVENTORY : optionally_tracks
    COMPANY ||--o{ OPERATING_CONFIGURATION : versions
    COMPANY_MEMBER o|--o{ OPERATING_CONFIGURATION : publishes
    OPERATING_CONFIGURATION ||--o{ OPERATING_HOURS : defines
    OPERATING_CONFIGURATION ||--o{ AVAILABILITY_SLOT : generates
    COMPANY ||--o{ AVAILABILITY_SLOT : owns
    COMPANY ||--o{ AVAILABILITY_BLOCK : scopes
    COMPANY_MEMBER ||--o{ AVAILABILITY_BLOCK : creates
    COMPANY_MEMBER ||--o{ ORDERS : customer
    AVAILABILITY_SLOT ||--o{ ORDERS : reserves
    COMPANY ||--o{ ORDERS : scopes
    ORDERS ||--|{ ORDER_ITEM : contains
    PRODUCT ||--o{ ORDER_ITEM : snapshots
    ORDERS ||--o{ ORDER_HISTORY : records
    COMPANY_MEMBER o|--o{ ORDER_HISTORY : acts
    ORDERS ||--o{ CUSTODY_ACTION : requests
    COMPANY_MEMBER ||--o{ CUSTODY_ACTION : requests
    AVAILABILITY_SLOT ||--o{ AVAILABILITY_EVENT : audits
    COMPANY_MEMBER o|--o{ AVAILABILITY_EVENT : changes
    COMPANY ||--o{ IDEMPOTENCY_RECORD : scopes
    COMPANY_MEMBER o|--o{ IDEMPOTENCY_RECORD : requests
    ORDERS o|--o{ IDEMPOTENCY_RECORD : results
    ORDERS ||--o{ PAYMENT : may_have
    PAYMENT ||--o| ESCROW : may_hold
    PAYMENT ||--o{ PAYMENT_EVENT : records
    ESCROW o|--o{ PAYMENT_EVENT : has_events

    COMPANY {
        uuid id PK
        string name
        string timezone
    }
    APP_USER {
        uuid id PK
        string identity_provider
        string identity_subject
        string email
        string status
    }
    COMPANY_MEMBER {
        uuid company_id PK, FK
        uuid user_id PK
        string role
        string status
    }
    CATEGORY {
        uuid id PK
        uuid company_id FK
        string slug
        string name
    }
    PRODUCT {
        uuid id PK
        uuid company_id PK, FK
        string sku
        string name
        numeric unit_price
        string currency
        boolean active
    }
    PRODUCT_INVENTORY {
        uuid company_id PK, FK
        uuid product_id PK, FK
        bigint stock_on_hand
        bigint reserved_quantity
    }
    OPERATING_CONFIGURATION {
        uuid id PK
        uuid company_id PK, FK
        integer version
        string timezone
        integer slot_capacity
        integer slot_duration_minutes
        integer minimum_lead_time_minutes
        integer cancellation_cutoff_minutes
        uuid created_by FK
        timestamp created_at
        string status
    }
    OPERATING_HOURS {
        uuid company_id PK, FK
        uuid configuration_id PK, FK
        smallint weekday PK
        time opens_at PK
        time closes_at
    }
    AVAILABILITY_SLOT {
        uuid id PK
        uuid company_id PK, FK
        uuid configuration_id FK
        timestamp starts_at
        timestamp ends_at
        integer capacity
        integer reserved_count
    }
    AVAILABILITY_BLOCK {
        uuid id PK
        uuid company_id PK, FK
        string type
        timestamp starts_at
        timestamp ends_at
        string reason
        uuid created_by FK
        timestamp created_at
    }
    ORDERS {
        uuid id PK
        uuid company_id PK, FK
        uuid customer_user_id FK
        uuid availability_slot_id FK
        string order_number
        string status
        string currency
        numeric subtotal
        numeric total
        bigint version
    }
    ORDER_ITEM {
        uuid id PK
        uuid company_id FK
        uuid order_id FK
        uuid product_id FK
        integer line_number
        string product_sku_snapshot
        string product_name_snapshot
        integer quantity
        numeric unit_price
        numeric line_total
    }
    ORDER_HISTORY {
        uuid id PK
        uuid company_id FK
        uuid order_id FK
        uuid actor_user_id FK
        string actor_role
        string action
        string from_status
        string to_status
        string reason
        timestamp occurred_at
    }
    CUSTODY_ACTION {
        uuid id PK
        uuid company_id FK
        uuid order_id FK
        uuid actor_user_id FK
        string actor_role
        string action
        string status
        string idempotency_key UK
        timestamp created_at
    }
    AVAILABILITY_EVENT {
        uuid id PK
        uuid company_id FK
        uuid availability_slot_id FK
        uuid actor_user_id FK
        string event_type
        timestamp occurred_at
    }
    IDEMPOTENCY_RECORD {
        uuid id PK
        uuid company_id FK
        uuid actor_user_id FK
        uuid order_id FK
        string operation
        string idempotency_key
        string request_hash
        timestamp expires_at
    }
    PAYMENT {
        uuid id PK
        uuid company_id FK
        uuid order_id FK
        string provider_code
        string provider_reference
        string status
        numeric amount
        string currency
    }
    ESCROW {
        uuid id PK
        uuid company_id FK
        uuid payment_id FK, UK
        string status
        numeric amount
        string currency
        bigint version
    }
    PAYMENT_EVENT {
        uuid id PK
        uuid company_id FK
        uuid payment_id FK
        uuid escrow_id FK
        string provider_code
        string provider_event_id
        string event_type
        timestamp occurred_at
    }
```

### Cardinalidades

| Relação | Cardinalidade exata | Observação |
| --- | --- | --- |
| `company` — `company_member` — `app_user` | Schema aplicado: `company` 1:N `company_member`; relação com `app_user` é conceitual | Uma associação por par empresa/identificador externo; a tabela/FK de identidade global ainda não existe. |
| `company` — `category` | 1:N | Cada categoria pertence a uma empresa; empresa pode não ter categorias. Requisito ainda não confirmado em `SPEC.md`. |
| `category` — `product` | 1:N, com `product.category_id` opcional | Produto pode estar sem categoria; categoria pode classificar muitos produtos. |
| `company` — `product` | 1:N | SKU é único dentro da empresa, não globalmente. |
| `product` — `product_inventory` | 1:0..1 | Linha de estoque só existe se controle de estoque for aprovado/ativado. |
| `company` — `operating_configuration` | 1:N | Uma empresa pode ter versões históricas; no máximo uma ativa por vez. |
| `operating_configuration` — `operating_hours` | 1:N | Vários intervalos de abertura por dia/configuração; dia sem linhas é fechado. |
| `operating_configuration` — `availability_slot` | 1:N | Cada faixa nasce sob uma versão de configuração e conserva seus horários já emitidos. |
| `operating_configuration` — `company_member` | 0..1:N | Cada versão criada na V2 guarda o membro `ADMIN` que a publicou; versões legadas podem não ter ator. |
| `company` — `availability_block` — `company_member` | 1:N para cada relação | Bloqueios/feriados são escopados ao tenant e guardam o `ADMIN`, intervalo, motivo e instante de criação. |
| `availability_slot` — `orders` | 1:N | Uma faixa pode aceitar até sua capacidade; não existe `UNIQUE` por pedido/faixa. |
| `company_member` — `orders` | 1:N para `customer_user_id` | No schema aplicado, o cliente é também o ator autorizado a criar o pedido; não há coluna `created_by_user_id`. |
| `orders` — `order_item` | 1:N | Pedido válido contém um ou mais itens. A garantia de ao menos um filho requer validação transacional da aplicação. |
| `product` — `order_item` | 1:N | Item referencia produto e armazena snapshot do nome/SKU/preço. |
| `orders` — `order_history` | 1:N | Cada evento pertence a um pedido; evento inicial e transições são gravados junto à operação. |
| `orders` — `custody_action` | 1:N, com no máximo uma intenção de cada tipo por pedido | V1 registra `RELEASE_REQUESTED` ou `REFUND_REQUESTED` com chave idempotente; não representa movimentação de fundos. |
| `availability_slot` — `availability_event` | 1:N `[Planejado]` | Eventos de mudança de capacidade/bloqueio de slots ainda não têm tabela na migration; `availability_block` registra os intervalos administrativos desta fatia. |
| `orders` — `payment` | 1:N `[Futuro]` | Permite tentativas distintas; regra de pagamento parcial/múltiplo ainda não foi aprovada. |
| `payment` — `escrow` | 1:0..1 `[Futuro]` | Um pagamento pode não gerar escrow; se gerar, há no máximo um agregado por pagamento neste desenho inicial. |
| `payment` — `payment_event` | 1:N `[Futuro]` | Webhooks/reconciliações podem gerar vários eventos; deduplicar por referência externa. |

Na notação Mermaid, `||` indica exatamente um, `o|` zero ou um, `|{` um ou muitos e `o{` zero ou muitos.

## 4. Dicionário de dados

Os tipos, nulabilidade e defaults das entidades ainda futuras são propostas de schema. As tabelas implementadas abaixo descrevem o schema efetivo das migrations V1–V3; IDs são fornecidos pela aplicação e timestamps usam `TIMESTAMPTZ`.

### `company` — empresa/tenant

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `id` | UUID | Não | Gerado pela aplicação | PK. |
| `name` | VARCHAR(160) | Não | — | Nome de exibição. |
| `timezone` | VARCHAR(64) | Não | — | Nome IANA; sem default até o produto escolher. |
| `created_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | Auditoria técnica. |

### `app_user` — identidade global `[Não implementado]`

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `id` | UUID | Não | `gen_random_uuid()` | PK. |
| `identity_provider` | VARCHAR(64) | Não | — | Provedor de identidade externo; a escolha do IdP está pendente. |
| `identity_subject` | VARCHAR(255) | Não | — | Identificador estável emitido pelo IdP; UNIQUE com `identity_provider`. |
| `email` | VARCHAR(320) | Sim | `NULL` | PII; guardar somente se necessário. Não usar como identidade imutável. |
| `display_name` | VARCHAR(160) | Sim | `NULL` | PII minimizada. |
| `status` | VARCHAR(16) | Não | `'ACTIVE'` | CHECK: `ACTIVE`, `DISABLED`. |
| `created_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |
| `updated_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |

Não há coluna de senha neste modelo: autenticação local não foi decidida. Se for aprovada, seu armazenamento exige desenho de segurança separado; nunca guardar senha em texto puro.

### `company_member` — associação usuário/empresa e RBAC

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `company_id` | UUID | Não | — | PK composta; FK `company(id)` `ON DELETE RESTRICT`. |
| `user_id` | UUID | Não | — | PK composta; identificador da identidade externa, sem FK para `app_user` no schema atual. |
| `role` | VARCHAR(16) | Não | — | CHECK: `CLIENTE`, `ATENDENTE`, `ADMIN`. |
| `status` | VARCHAR(16) | Não | `'ACTIVE'` | CHECK: `ACTIVE`, `DISABLED`. |
| `joined_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |

PK `(company_id, user_id)`; o vínculo deve ser desativado, não apagado, para preservar referências/auditoria.

### `category` — categoria de catálogo `[Opcional — validar escopo]`

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `id` | UUID | Não | Gerado pela aplicação | Parte da PK composta `(company_id, id)`. |
| `company_id` | UUID | Não | — | FK `company(id)` `ON DELETE RESTRICT`. |
| `slug` | VARCHAR(80) | Não | — | UNIQUE `(company_id, slug)`. |
| `name` | VARCHAR(120) | Não | — | — |
| `description` | VARCHAR(500) | Sim | `NULL` | — |
| `status` | VARCHAR(16) | Não | `'ACTIVE'` | CHECK: `ACTIVE`, `INACTIVE`. |
| `created_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |
| `updated_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |

### `product` — item de catálogo

Tabela implementada na migration V3 para preço atual e disponibilidade do produto por tenant. CRUD de catálogo permanece fora desta fatia.

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `id` | UUID | Não | Gerado pela aplicação | Parte da PK composta `(company_id, id)`. |
| `company_id` | UUID | Não | — | FK `company(id)` `ON DELETE RESTRICT`. |
| `sku` | VARCHAR(80) | Não | — | UNIQUE `(company_id, sku)`. |
| `name` | VARCHAR(160) | Não | — | — |
| `unit_price` | NUMERIC(19,4) | Não | — | CHECK `>= 0`; preço não vem do cliente. |
| `currency` | CHAR(3) | Não | — | CHECK de formato `^[A-Z]{3}$`; moeda corrente do produto. |
| `active` | BOOLEAN | Não | `TRUE` | Item inativo não entra em novos pedidos. |
| `created_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |
| `updated_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |

### `product_inventory` — estoque opcional `[Fora do escopo confirmado]`

Uma linha por produto com controle de estoque ativo. Não criar esta tabela até produto confirmar que catálogo também representa inventário finito.

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `company_id` | UUID | Não | — | PK composta; integra a FK composta ao produto. |
| `product_id` | UUID | Não | — | PK composta; FK `(company_id, product_id)` → `product`; `ON DELETE RESTRICT`. |
| `stock_on_hand` | BIGINT | Não | — | CHECK `>= 0`. |
| `reserved_quantity` | BIGINT | Não | `0` | CHECK `>= 0` e `<= stock_on_hand`. |
| `version` | BIGINT | Não | `0` | Controle otimista. |
| `updated_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |

### `operating_configuration` — parâmetros versionados de funcionamento

| Coluna | Tipo | Nulo? | Chaves e regras |
| --- | --- | --- | --- |
| `id` | UUID | Não | Parte da PK `(company_id, id)`. |
| `company_id` | UUID | Não | FK `company(id)` `ON DELETE RESTRICT`. |
| `version` | INTEGER | Não | CHECK `> 0`; UNIQUE `(company_id, version)`. |
| `cancellation_cutoff_minutes` | INTEGER | Não | CHECK `>= 0`; preservado ao publicar nova versão. |
| `timezone` | VARCHAR(64) | Não | Zona IANA usada para converter a agenda local em instantes. V2 copia o fuso atual de `company`. |
| `slot_duration_minutes` | INTEGER | Sim | CHECK `> 0`; definido por `ADMIN`. `NULL` representa configuração legada/incompleta, não um default. |
| `minimum_lead_time_minutes` | INTEGER | Sim | CHECK `>= 0`; definido por `ADMIN`. |
| `slot_capacity` | INTEGER | Sim | CHECK `> 0`; capacidade-base usada quando ainda não existe linha em `availability_slot`. |
| `created_by` | UUID | Sim | FK composta para `company_member`; nulo apenas nas versões anteriores à V2. |
| `created_at` | TIMESTAMPTZ | Não | Instante da criação da versão; V2 preenche versões existentes com o instante da migration. |
| `status` | VARCHAR(16) | Não | CHECK: `DRAFT`, `ACTIVE`, `RETIRED`; no máximo uma versão `ACTIVE` por empresa. |

Cada `PUT` publica uma nova versão imutável, registra o ator e aposenta a anterior na mesma transação. Se ainda não houver configuração, `expectedVersion=0` cria a versão 1. Parâmetros sem decisão de produto não recebem defaults; uma versão incompleta não oferece disponibilidade.

### `operating_hours` — intervalos semanais

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `company_id` | UUID | Não | — | Parte da FK composta para `operating_configuration`. |
| `configuration_id` | UUID | Não | — | PK composta com `weekday`, `opens_at`; FK composta para configuração, `ON DELETE RESTRICT`. |
| `weekday` | SMALLINT | Não | — | PK composta; CHECK `1..7` (segunda a domingo, conforme ISO). |
| `opens_at` | TIME | Não | — | PK composta; horário local da configuração. |
| `closes_at` | TIME | Não | — | CHECK `closes_at > opens_at`; um intervalo não cruza meia-noite. |

Múltiplas linhas podem representar pausas e mais de um período aberto no mesmo dia. Dias sem linhas são fechados. Intervalos sobrepostos são recusados pela aplicação.

### `availability_block` — bloqueios e feriados

| Coluna | Tipo | Nulo? | Chaves e regras |
| --- | --- | --- | --- |
| `id` | UUID | Não | Gerado pela aplicação; parte da PK composta `(company_id, id)`. |
| `company_id` | UUID | Não | Escopo do tenant. |
| `type` | VARCHAR(16) | Não | CHECK: `BLOCK`, `HOLIDAY`. |
| `starts_at`, `ends_at` | TIMESTAMPTZ | Não | Intervalo semiaberto `[starts_at, ends_at)`; `ends_at > starts_at`. Persistido como instante após conversão do fuso configurado. |
| `reason` | VARCHAR(500) | Não | Motivo informado pelo `ADMIN`. |
| `created_by` | UUID | Não | FK composta para o membro `ADMIN` que criou o registro. |
| `created_at` | TIMESTAMPTZ | Não | Auditoria técnica. |

Bloqueios de dia inteiro são armazenados entre as meias-noites locais da data e do dia seguinte; bloqueios parciais usam horários locais. Qualquer slot que se sobreponha ao intervalo é removido da resposta de disponibilidade. Registros existentes não são apagados por alteração da configuração.

### `availability_slot` — faixa reservável

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `id` | UUID | Não | Gerado pela aplicação | Parte da PK composta `(company_id, id)`. |
| `company_id` | UUID | Não | — | FK `company(id)` `ON DELETE RESTRICT`. |
| `configuration_id` | UUID | Não | — | FK composta `(company_id, configuration_id)` → `operating_configuration`; `ON DELETE RESTRICT`. |
| `starts_at` | TIMESTAMPTZ | Não | — | Início absoluto, calculado a partir do fuso configurado. |
| `ends_at` | TIMESTAMPTZ | Não | — | CHECK `ends_at > starts_at`. |
| `capacity` | INTEGER | Não | — | CHECK `> 0`; capacidade efetiva da faixa, que pode diferir da capacidade-base da configuração. |
| `reserved_count` | INTEGER | Não | `0` | CHECK `>= 0`; contador transacional de pedidos ativos. |

UNIQUE `(company_id, starts_at, ends_at)` impede gerar duas linhas para a mesma faixa exata. Não impor restrição de não sobreposição até decidir se serviços/durações diferentes podem se sobrepor. `reserved_count` pode exceder `capacity` temporariamente quando administrador reduz capacidade abaixo das reservas existentes; nesse caso, novas reservas ficam bloqueadas até a ocupação cair, conforme `SPEC.md`.

Na consulta de disponibilidade, faixas são calculadas a partir de `operating_hours`; a capacidade-base vem da configuração e `availability_slot` fornece capacidade/ocupação persistidas quando a faixa já possui reservas. A criação do pedido continua responsável pela reserva atômica final.

### `orders` — pedido

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `id` | UUID | Não | Gerado pela aplicação | Parte da PK composta `(company_id, id)`. |
| `company_id` | UUID | Não | — | Parte da PK composta e das FKs compostas para membership e slot. |
| `customer_user_id` | UUID | Não | — | FK composta `(company_id, customer_user_id)` → `company_member`; `ON DELETE RESTRICT`. |
| `availability_slot_id` | UUID | Não | — | FK composta `(company_id, availability_slot_id)` → `availability_slot`; `ON DELETE RESTRICT`. |
| `order_number` | VARCHAR(40) | Não | — | UNIQUE `(company_id, order_number)`. |
| `status` | VARCHAR(20) | Não | `'PENDENTE'` | CHECK com os cinco estados de `SPEC.md`. |
| `currency` | CHAR(3) | Não | — | Código obtido do catálogo e persistido no pedido. |
| `subtotal` | NUMERIC(19,4) | Não | — | CHECK `>= 0`; calculado no servidor. |
| `total` | NUMERIC(19,4) | Não | — | CHECK `>= 0`; nesta fatia coincide com o subtotal. |
| `version` | BIGINT | Não | `0` | Incrementar em toda atualização concorrente. |
| `created_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |
| `updated_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |

Pedido cancelado/concluído é mantido, não removido. O schema não tem unicidade por cliente/faixa; a repetição da mesma operação não é deduplicada por chave de idempotência nesta fatia.

### `order_item` — item e snapshot do pedido

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `id` | UUID | Não | Gerado pela aplicação | PK. |
| `company_id` | UUID | Não | — | Parte das FKs compostas de tenant. |
| `order_id` | UUID | Não | — | FK `(company_id, order_id)` → `orders`; `ON DELETE RESTRICT`. |
| `product_id` | UUID | Não | — | FK `(company_id, product_id)` → `product`; `ON DELETE RESTRICT`. |
| `line_number` | INTEGER | Não | — | CHECK `> 0`; UNIQUE `(company_id, order_id, line_number)`. |
| `product_sku_snapshot` | VARCHAR(80) | Não | — | Snapshot imutável. |
| `product_name_snapshot` | VARCHAR(160) | Não | — | Snapshot imutável. |
| `quantity` | INTEGER | Não | — | CHECK `> 0`. |
| `unit_price` | NUMERIC(19,4) | Não | — | CHECK `>= 0`; snapshot do preço aceito. |
| `line_total` | NUMERIC(19,4) | Não | — | CHECK `>= 0`; calculado no servidor. |

O pedido deve conter pelo menos um item. Uma FK não garante cardinalidade mínima do lado filho; o caso de uso rejeita uma lista vazia e grava pedido, itens e histórico na mesma transação.

O schema aplicado não tem CHECK de consistência entre `line_total`, quantidade e preço; o caso de uso calcula a linha no servidor antes de persistir. O total agregado é calculado no mesmo fluxo.

### `order_history` — auditoria do pedido

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `id` | UUID | Não | Gerado pela aplicação | PK. |
| `company_id` | UUID | Não | — | Parte da FK composta para pedido e ator. |
| `order_id` | UUID | Não | — | FK `(company_id, order_id)` → `orders`; `ON DELETE RESTRICT`. |
| `actor_user_id` | UUID | Sim | `NULL` | FK composta `(company_id, actor_user_id)` → `company_member`; `ON DELETE RESTRICT`; `NULL` para evento do sistema. |
| `actor_role` | VARCHAR(16) | Não | — | CHECK: `CLIENTE`, `ATENDENTE`, `ADMIN` ou `SYSTEM`. |
| `action` | VARCHAR(32) | Não | — | A criação registra `CREATED`; CHECK exige estados preenchidos para `STATUS_CHANGED`. |
| `from_status` | VARCHAR(20) | Sim | `NULL` | Nulo no evento inicial; sem CHECK de enum no schema atual. |
| `to_status` | VARCHAR(20) | Sim | `NULL` | Estado inicial `PENDENTE`; CHECK obrigatório apenas para `STATUS_CHANGED`. |
| `reason` | VARCHAR(500) | Sim | `NULL` | — |
| `occurred_at` | TIMESTAMPTZ | Não | — | Instante definido pela aplicação. |

Gravação e mudança de `orders.status` são atômicas nos fluxos implementados. A migration não configura grants nem RLS; roles de runtime e política append-only precisam ser definidas na implantação.

### `custody_action` — intenção de custódia sem provedor

Esta tabela é a única parte de custódia persistida na V1. Uma linha pendente registra que a aplicação solicitou liberação após conclusão ou estorno após cancelamento. Não há saldo, pagamento associado, provedor, execução assíncrona ou confirmação de liquidação; portanto, não declarar que fundos foram movimentados.

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `id` | UUID | Não | Gerado pela aplicação | PK. |
| `company_id` | UUID | Não | — | Parte das FKs compostas. |
| `order_id` | UUID | Não | — | FK composta para `orders`; `ON DELETE RESTRICT`. |
| `actor_user_id` | UUID | Não | — | FK composta para `company_member`; ator que disparou a transição. |
| `actor_role` | VARCHAR(16) | Não | — | CHECK: `CLIENTE`, `ATENDENTE` ou `ADMIN`. |
| `action` | VARCHAR(24) | Não | — | `RELEASE_REQUESTED` ou `REFUND_REQUESTED`. |
| `status` | VARCHAR(16) | Não | — | `PENDING`; representa intenção não processada. |
| `idempotency_key` | VARCHAR(120) | Não | — | UNIQUE `(company_id, idempotency_key)`; chave composta do pedido e ação. |
| `created_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | Instante da intenção. |

UNIQUE `(company_id, order_id, action)` impede registrar duas intenções iguais para o mesmo pedido. A gravação é transacional com a transição e o histórico; não há chamada externa dentro da transação.

### `availability_event` — auditoria adicional de faixas `[Planejado]`

Esta tabela não é criada pelas migrations atuais. Nesta fatia, a criação de bloqueios/feriados é auditada como registro append-only em `availability_block`; versões da configuração guardam `created_by` e `created_at`. Um event log separado será necessário se houver edição, desbloqueio ou alteração direta de capacidade de slots.

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `id` | UUID | Não | `gen_random_uuid()` | PK. |
| `company_id` | UUID | Não | — | Parte das FKs compostas. |
| `availability_slot_id` | UUID | Não | — | FK composta para `availability_slot`; `ON DELETE RESTRICT`. |
| `actor_user_id` | UUID | Sim | `NULL` | FK composta para `company_member`; `NULL` para ação automática. |
| `event_type` | VARCHAR(24) | Não | — | CHECK: `BLOCKED`, `UNBLOCKED`, `CAPACITY_CHANGED`, `CREATED`. |
| `previous_capacity` | INTEGER | Sim | `NULL` | Capturado em alteração de capacidade. |
| `new_capacity` | INTEGER | Sim | `NULL` | CHECK `> 0` quando presente. |
| `reason` | VARCHAR(500) | Sim | `NULL` | Obrigatório para bloqueio/alteração administrativa. |
| `occurred_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | Append-only. |

### `idempotency_record` — deduplicação de comandos

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `id` | UUID | Não | `gen_random_uuid()` | PK. |
| `company_id` | UUID | Não | — | FK `company(id)` `ON DELETE RESTRICT`. |
| `actor_user_id` | UUID | Sim | `NULL` | FK composta para `company_member`; `NULL` para ator de serviço. |
| `operation` | VARCHAR(80) | Não | — | Escopo lógico, por exemplo, `CREATE_ORDER`. |
| `idempotency_key` | VARCHAR(200) | Não | — | UNIQUE `(company_id, operation, idempotency_key)`. |
| `request_hash` | CHAR(64) | Não | — | Hash do payload normalizado; reuso com hash diferente conflita. |
| `order_id` | UUID | Sim | `NULL` | FK `(company_id, order_id)` → `orders`; `ON DELETE RESTRICT`. |
| `response_status` | SMALLINT | Sim | `NULL` | Código HTTP persistido após resultado. |
| `created_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |
| `expires_at` | TIMESTAMPTZ | Não | — | Retenção precisa ser definida; CHECK `> created_at`. |

### `payment` — tentativa financeira `[Futuro — fora do MVP]`

Não criar para a v1 enquanto o requisito `RF-016` do `SPEC.md` estiver vigente.

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `id` | UUID | Não | Gerado pela aplicação | Parte da PK composta `(company_id, id)`. |
| `company_id` | UUID | Não | — | FK `company(id)` `ON DELETE RESTRICT`. |
| `order_id` | UUID | Não | — | FK composta para `orders`; `ON DELETE RESTRICT`. |
| `provider_code` | VARCHAR(40) | Não | — | Adapter/provedor permitido. |
| `provider_reference` | VARCHAR(160) | Sim | `NULL` | Referência externa; UNIQUE parcial por empresa/provedor quando preenchida. |
| `status` | VARCHAR(24) | Não | `'PENDING'` | Máquina de estados a definir com provedor. |
| `amount` | NUMERIC(19,4) | Não | — | CHECK `> 0`; valor/moeda definidos pelo servidor. |
| `currency` | CHAR(3) | Não | — | Código ISO 4217. |
| `idempotency_key` | VARCHAR(200) | Não | — | UNIQUE `(company_id, provider_code, idempotency_key)` conforme contrato futuro. |
| `version` | BIGINT | Não | `0` | Controle otimista. |
| `created_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |
| `updated_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |

### `escrow` — estado de custódia lógica `[Futuro — fora do MVP]`

`escrow` registra referências/estado de uma integração; por si só não é ledger contábil nem prova de que a plataforma detém fundos.

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `id` | UUID | Não | `gen_random_uuid()` | PK; UNIQUE `(company_id, id)`. |
| `company_id` | UUID | Não | — | FK `company(id)` `ON DELETE RESTRICT`. |
| `payment_id` | UUID | Não | — | UNIQUE; FK composta para `payment`; `ON DELETE RESTRICT`. |
| `status` | VARCHAR(24) | Não | `'AWAITING_FUNDING'` | Estados e transições dependem do provedor/regulação. |
| `amount` | NUMERIC(19,4) | Não | — | CHECK `> 0`. |
| `currency` | CHAR(3) | Não | — | Deve corresponder ao pagamento. |
| `version` | BIGINT | Não | `0` | Controle otimista. |
| `created_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |
| `updated_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | — |

### `payment_event` — eventos financeiros `[Futuro — fora do MVP]`

| Coluna | Tipo | Nulo? | Default | Chaves e regras |
| --- | --- | --- | --- | --- |
| `id` | UUID | Não | `gen_random_uuid()` | PK. |
| `company_id` | UUID | Não | — | Parte das FKs compostas. |
| `payment_id` | UUID | Não | — | FK composta para `payment`; `ON DELETE RESTRICT`. |
| `escrow_id` | UUID | Sim | `NULL` | FK composta para `escrow`; `ON DELETE RESTRICT`. |
| `provider_code` | VARCHAR(40) | Não | — | Snapshot do provedor para deduplicação/consulta. |
| `provider_event_id` | VARCHAR(160) | Sim | `NULL` | UNIQUE parcial `(company_id, provider_code, provider_event_id)` quando não nulo. |
| `event_type` | VARCHAR(40) | Não | — | Tipo allowlist, sem payload bruto. |
| `from_status` | VARCHAR(24) | Sim | `NULL` | Estado anterior, se aplicável. |
| `to_status` | VARCHAR(24) | Sim | `NULL` | Estado novo, se aplicável. |
| `payload_hash` | CHAR(64) | Sim | `NULL` | Hash para correlação/replay; não substitui verificação de assinatura. |
| `occurred_at` | TIMESTAMPTZ | Não | `CURRENT_TIMESTAMP` | Append-only. |

## 5. FKs, deleção e isolamento por tenant

### Regras de deleção

| Relação FK | `ON DELETE` proposto | Motivo |
| --- | --- | --- |
| `company` → qualquer tabela tenant-owned | `RESTRICT` | Empresa deve ser suspensa/arquivada; não apagar pedidos e auditoria em cascata. |
| `app_user` → `company_member` | `RESTRICT` | Desativar identidade/membership; preservar autoria histórica. |
| `company_member` → `orders`, `order_history`, `operating_configuration`, `availability_block`, `availability_event` | `RESTRICT` | Não apagar identidade referenciada; anonimização deve preservar IDs de auditoria ou usar política própria. |
| `category` → `product` | `RESTRICT` | Desativar categoria, não remover classificação em uso. |
| `product` → `product_inventory`, `order_item` | `RESTRICT` | Estoque e snapshot de pedido não podem perder referência por exclusão física. |
| `operating_configuration` → `operating_hours`, `availability_slot` | `RESTRICT` | Configuração/horários referenciados são versionados e aposentados, não removidos. |
| `company` → `availability_block` | `RESTRICT` | Preservar bloqueios/feriados e sua autoria. |
| `availability_slot` → `orders` e `availability_event` | `RESTRICT` | Preservar agendamentos e histórico da faixa. |
| `orders` → `order_item`, `order_history`, `payment`, `idempotency_record` | `RESTRICT` | Não apagar pedido/histórico/resultado financeiro; usar estados terminais e retenção aprovada. |
| `payment` → `escrow`, `payment_event` | `RESTRICT` | Preservar auditoria externa; nenhum hard delete financeiro. |

As relações tenant-owned implementadas usam FKs compostas com `company_id`, por exemplo `(company_id, availability_slot_id)`. As tabelas `orders`, `product` e `availability_slot` usam chave primária composta `(company_id, id)`; se uma tabela futura usar `id` global como PK, deverá também declarar `UNIQUE (company_id, id)` para suportar essas FKs. `customer_user_id` e `actor_user_id` são vinculados a `company_member` junto a `company_id`.

### Controles de isolamento

1. Toda query de leitura/escrita inclui `company_id` derivado do contexto autenticado; UUID não substitui autorização.
2. FKs compostas impedem associar pedido, produto, horário, usuário ou evento de outra empresa.
3. Roles de runtime e migration são distintas; a aplicação não é proprietária das tabelas nem pode contornar RLS.
4. PostgreSQL RLS é defesa adicional a avaliar. Só ativar depois de definir como o tenant autenticado é propagado/limpo em cada transação e conexão do pool e testar com a role real da aplicação.
5. `metadata` e logs não devem registrar credenciais, dados de cartão ou PII desnecessária.

RLS não existe no repositório e não é substituto das FKs, filtro por tenant ou autorização da aplicação.

## 6. Índices e restrições

Índices abaixo são candidatos derivados das jornadas de `SPEC.md`; validar com plano de execução e volume antes de mantê-los.

### `UNIQUE` e índices compostos

| Nome proposto | Colunas/predicado | Proteção/consulta |
| --- | --- | --- |
| `uq_company_slug` | `company(slug)` | Identificador público da empresa. |
| `uq_app_user_identity_subject` | `app_user(identity_provider, identity_subject)` | Evita duplicar identidade emitida pelo mesmo IdP. |
| `pk_company_member` | `company_member(company_id, user_id)` | Uma associação/role vigente por usuário e tenant. |
| `uq_category_company_slug` | `category(company_id, slug)` | Evita colisão de categoria dentro do tenant. |
| `uq_product_company_sku` | `product(company_id, sku)` | Evita duplicar SKU no tenant. |
| `uq_operating_configuration_company_version` | `operating_configuration(company_id, version)` | Versões monotônicas por empresa. |
| `uq_operating_configuration_one_active` | `operating_configuration(company_id) WHERE status = 'ACTIVE'` | No máximo uma configuração ativa por tenant. |
| `uq_operating_hours_interval` | `operating_hours(configuration_id, weekday, opens_at)` | Evita duplicar início de intervalo semanal. |
| `ix_availability_block_company_range` | `availability_block(company_id, starts_at, ends_at)` | Localiza bloqueios que se sobrepõem ao dia consultado. |
| `uq_availability_slot_exact_time` | `availability_slot(company_id, starts_at, ends_at)` | Evita duas linhas para a mesma faixa exata. |
| `uq_orders_company_order_number` | `orders(company_id, order_number)` | Número de pedido único por tenant. |
| `uq_order_item_line_number` | `order_item(company_id, order_id, line_number)` | Linha única por pedido. |
| `uq_idempotency_scope_key` | `idempotency_record(company_id, operation, idempotency_key)` | Impede pedido duplicado por retry/replay da mesma operação. |
| `uq_payment_provider_reference` `[Futuro]` | `payment(company_id, provider_code, provider_reference) WHERE provider_reference IS NOT NULL` | Deduplica referência externa. |
| `uq_payment_provider_event` `[Futuro]` | `payment_event(company_id, provider_code, provider_event_id) WHERE provider_event_id IS NOT NULL` | Deduplica webhook/evento por provedor. |
| `uq_escrow_payment` `[Futuro]` | `escrow(payment_id)` | No máximo um escrow por pagamento neste modelo inicial. |

Não criar `UNIQUE(company_id, availability_slot_id)` em `orders`: impediria capacidade maior que um. Também não criar `UNIQUE(customer_user_id, availability_slot_id)` sem decisão de produto que proíba pedidos distintos do mesmo cliente na mesma faixa.

### Índices de leitura/ocupação

- `ix_orders_company_status_created_at` em `orders(company_id, status, created_at DESC, id DESC)` para fila de operação.
- `ix_orders_company_customer_created_at` em `orders(company_id, customer_user_id, created_at DESC, id DESC)` para histórico do cliente.
- `ix_availability_block_company_range` em `availability_block(company_id, starts_at, ends_at)` para verificar sobreposição de bloqueios.
- `ix_product_company_category_active` em `product(company_id, category_id, active)` se categorias forem aprovadas.
- `ix_order_history_order_time` em `order_history(company_id, order_id, occurred_at, id)` para timeline estável.
- `[Planejado]` `ix_availability_event_slot_time` em `availability_event(company_id, availability_slot_id, occurred_at)`.
- `[Futuro]` `ix_payment_order_created_at` em `payment(company_id, order_id, created_at DESC)` e índice de eventos por `payment_id, occurred_at`.

Cada FK deve ter índice de suporte quando não for prefixo de PK/índice existente. Evitar índice redundante ou índice isolado de baixa seletividade sem evidência.

### `CHECK` e integridade de domínio

- As migrations restringem role/status de membership, status da configuração, status do pedido, tipo de bloqueio, ações/status de custódia e role/ação do histórico aos valores definidos. Não existem tabelas `app_user` nem status de empresa no schema atual.
- `unit_price`, `subtotal`, `total`, `line_total` e montantes financeiros não negativos; `quantity > 0`.
- `slot_duration_minutes > 0`; `minimum_lead_time_minutes >= 0`; `cancellation_cutoff_minutes >= 0`.
- `weekday BETWEEN 1 AND 7`; `closes_at > opens_at`; `ends_at > starts_at`.
- `capacity > 0`; `reserved_count >= 0`; o adapter reserva condicionalmente quando `reserved_count < capacity` e não há bloqueio sobreposto.
- `stock_on_hand >= 0`; `reserved_quantity >= 0 AND reserved_quantity <= stock_on_hand` quando o inventário for parte do escopo.
- A migration V3 valida `product.currency` por regex de três letras maiúsculas; não há allowlist de moeda por tenant nem regra de arredondamento fiscal.
- Configuração com `effective_until > effective_from` quando fim estiver preenchido.
- `orders.status` tem CHECK de estados; `order_history` exige `from_status` e `to_status` em ações `STATUS_CHANGED`, mas não valida seus valores como enum.

Não há constraint SQL simples que imponha um limite agregado de linhas em `orders`. A garantia da capacidade vem da reserva atômica em `availability_slot`, com `CHECK` de não negatividade e todas as mutações seguindo o protocolo transacional. `reserved_count` deve ser atualizado junto ao pedido e periodicamente reconciliado com estados ativos; não manter duas contagens independentes.

## 7. Concorrência, transações e auditoria

### Reserva sem overbooking

1. Abrir transação.
2. Se a linha de `availability_slot` ainda não existir, bloquear a linha de `company` com `SELECT ... FOR UPDATE`, verificar novamente e materializar a faixa. O lock do tenant só é usado na criação inicial da faixa.
3. Atualizar condicionalmente `availability_slot.reserved_count` se estiver abaixo da capacidade e não houver `availability_block` sobreposto. Esta atualização atômica é a estratégia definida em [ADR-0002](../adr/ADR-0002-controle-de-concorrencia-em-agendamentos.md); cancelamentos implementados liberam capacidade na mesma transação.
4. Se nenhuma linha for atualizada ou a capacidade estiver cheia, fazer rollback e responder `409 Conflict` (`SLOT_UNAVAILABLE`).
5. Se houver inventário habilitado, reservar quantidade em `product_inventory` com condição de saldo suficiente na mesma transação; falha também desfaz o pedido e o slot.
6. Persistir `orders`, `order_item` e `order_history` na mesma transação. Não chamar serviço externo enquanto a transação está aberta.
7. Cancelamento ou conclusão decrementa capacidade exatamente uma vez. Cancelamento também grava `REFUND_REQUESTED`; conclusão grava `RELEASE_REQUESTED`. São intenções internas, não chamadas nem liquidações financeiras.

O contador `reserved_count` é a fonte transacional escolhida para permitir um limite condicional no próprio banco sem contar linhas sob corrida. A contrapartida é risco de drift por escrita que contorne o caso de uso; por isso, bloquear DML direto para usuários operacionais, reconciliar com pedidos ativos e alertar divergência. A troca para outra estratégia exige testes concorrentes e revisão do ADR.

### Atualização concorrente de pedido

`orders.version` incrementa em cada mudança. A atualização exige a versão observada (`WHERE id = ? AND company_id = ? AND version = ?`); zero linhas modificadas significa conflito de concorrência. O caso de uso não pode sobrescrever uma confirmação/cancelamento concorrente e responde `409 Conflict` (`ORDER_VERSION_CONFLICT`). Registrar `order_history` somente junto ao commit da mudança.

Uma futura alteração de faixa deverá reservar o novo horário antes de liberar o anterior dentro da mesma transação, com locks de slots em ordem estável. Se não houver capacidade no novo horário, rollback deverá conservar a reserva e dados originais.

### Auditoria append-only

- `order_history` registra evento inicial, mudança de estado, alteração administrativa e cancelamento com ator/role, timestamp, motivo e estados anterior/novo quando aplicável.
- Eventos são inseridos na mesma transação da alteração que descrevem.
- Role runtime recebe `INSERT` e leitura autorizada, sem `UPDATE`/`DELETE` em histórico; retenção e anonimização devem respeitar exigências legais.
- `custody_action` é persistido atomicamente como intenção idempotente; não comprova liberação/estorno de fundos e não deve ser interpretado como ledger.
- `availability_block` é append-only para registrar criação do bloqueio/feriado, com ator, instante e motivo; `operating_configuration` mantém versões com ator e instante de publicação.
- `availability_event` continua `[Planejado]` para auditoria de alterações diretas em slots; alterações de acesso/roles precisam de evento de auditoria correspondente.
- `payment_event` só existirá se a integração financeira for aprovada; webhooks devem ser validados e idempotentes.

## 8. Alinhamento com o repositório e plano de evolução

| Item | Situação observada | Ação necessária |
| --- | --- | --- |
| PostgreSQL | Dependência local declarada como PostgreSQL 17 no Compose; porta presa ao loopback e volume nomeado. | Definir ambiente gerenciado e roles por finalidade antes de produção. |
| JDBC/Flyway/driver | Dependências declaradas; migrations V1–V3 e adapters JDBC implementados. V1–V3 foram aplicadas pelo Flyway em PostgreSQL 17 descartável; o banco PostgreSQL local do Compose não foi usado nesta validação. | Integrar datasource/roles e validar instalação/upgrade automático no ambiente de deploy. |
| `company`, `company_member` | Criados na migration V1 como base mínima de tenant e RBAC. `app_user` ainda não foi implementado. | Integrar identidade real e ciclo de vida de usuários em fatia própria. |
| `category`, `product` | `product` foi criado em V3, com preço/moeda/ativo e FK composta de `order_item`; `category` não existe. | CRUD de catálogo e aprovação de categorias continuam em fatias próprias. |
| `product_inventory` | Não existe e controle de estoque por item não está especificado. | Manter opcional; não criar tabela nem travas de estoque até validar escopo e política de reserva. |
| `operating_configuration`, `operating_hours`, `availability_slot`, `availability_block` | V1 contém configuração-base e slots; V2 adiciona fuso, duração, antecedência, capacidade-base, horários semanais e bloqueios/feriados. Consulta, configuração `ADMIN` e reserva transacional estão implementadas. | Configurar valores específicos do tenant e validar também as rotas no ambiente de deploy. |
| `orders`, `order_item`, `order_history` | Criados em V1; JDBC cria pedidos `PENDENTE`, snapshots e evento inicial na transação, lista/transiciona e consulta detalhe com escopo do ator. V3 impõe a FK do item ao catálogo. | Alteração de pedido, retenção e endpoint de consulta de eventos continuam em fatias próprias. |
| `custody_action` | Criado na migration V1 para intenções pendentes idempotentes, sem conexão financeira real. | Implementar provedor, reconciliação, estados financeiros e controles legais somente em futura decisão aprovada. |
| `payment`, `escrow`, `payment_event` | Não existem; pagamentos e custódia real estão fora da v1. | Não criar até definir provedor, jurídico e modelo de liquidação. |
| Constraints, índices e RLS | Constraints/índices das migrations foram aplicados e testados em PostgreSQL 17 descartável; RLS e grants de produção não existem. | Definir roles mínimas e decidir se RLS é necessária; testar no ambiente de deploy. |

## 9. Decisões pendentes para evoluções futuras

- Cadastro/IdP, usuários globais versus membership, delegação de pedidos e ciclo de vida de contas.
- Aprovação de categorias e controle de estoque por produto.
- Expiração de `PENDENTE`; duração, fuso, antecedência mínima e capacidade agora são parâmetros por tenant, sem defaults globais.
- Prazo de alteração/cancelamento e como uma redução de capacidade afeta pedidos já reservados.
- Moedas suportadas, precisão/arredondamento, impostos/descontos e estratégia de `order_number`.
- Política de idempotência/retention, volume de histórico, anonimização/expurgo e requisitos legais.
- RLS, propagação de tenant via pool, roles de banco e privilégios de DML.
- Integração financeira real: fora desta fatia; definir provedor, cardinalidade de tentativas, captura, chargeback, reembolso, liquidação e reconciliação antes de movimentar fundos.

## 10. Por que fizemos assim

O modelo separa empresa, identidade e membership para permitir um usuário operar em mais de um tenant sem tornar seu papel global. `company_id` em todas as tabelas operacionais e FKs compostas impedem referências cruzadas no próprio banco; filtros de aplicação e eventual RLS complementam, mas não substituem, essas garantias.

O catálogo e os itens do pedido são separados para manter snapshots históricos. `availability_slot` concentra a capacidade que precisa ser protegida sob concorrência; um contador atualizado condicionalmente dentro da mesma transação fornece uma decisão atômica, enquanto `orders.version` detecta alterações concorrentes no agregado. O custo é manter o contador sincronizado, mitigado por DML restrito e reconciliação. Índices seguem filas e consultas por tenant, horário e histórico, evitando unicidades que bloqueariam pedidos válidos em faixas com capacidade maior que um.

Por fim, `custody_action` registra apenas intenções transacionais e idempotentes. Separá-las de `payment`/`escrow` impede que uma transição de pedido seja confundida com confirmação de fundos ou liquidação por um provedor ainda não escolhido.
