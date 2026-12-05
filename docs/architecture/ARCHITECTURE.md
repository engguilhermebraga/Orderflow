# ARCHITECTURE — Arquitetura do Orderflow

## Status e fontes

Este documento descreve a arquitetura alvo do MVP e distingue esse desenho do código existente.

- `docs/product/PRODUCT_BRIEF.md` **não foi encontrado** neste checkout. Não foi possível usá-lo como fonte.
- [SPEC.md](../../SPEC.md) é a referência funcional disponível. Define pedidos agendados, capacidade por faixa, RBAC, máquina de estados, auditoria e ausência de pagamento/custódia no MVP.
- Já existem Controllers/DTOs, casos de uso, domínio, ports, adapters JDBC, migrations V1–V3 e tratamento centralizado de erros para disponibilidade e pedidos. Não há entidades JPA. A aplicação exige um `OrderflowPrincipal` confiável, mas não integra um IdP de produção.
- `pom.xml` declara Java 25, Spring Boot 4.1.2, Spring MVC, Spring Data JPA, Bean Validation, Flyway e driver PostgreSQL.
- `compose.yml` inicia somente PostgreSQL 17 para desenvolvimento local. Não há `Dockerfile`, proxy HTTPS, backups ou workflow de deploy no repositório.

Componentes e diagramas marcados como `[Planejado]` continuam sendo decisões de arquitetura alvo. Criação e consulta de pedidos, reserva de capacidade, catálogo mínimo e validação de horário estão implementados. Parâmetros de capacidade, antecedência e cancelamento continuam configuráveis por tenant ou dependentes das decisões pendentes em `SPEC.md`.

## 1. Estilo arquitetural

Adotar um **monólito modular em camadas**, com dependências direcionadas ao núcleo e portas/adapters para infraestrutura. O objetivo é começar com uma implantação simples sem acoplar regras de pedidos a Spring, HTTP, JPA ou a fornecedores externos.

### Organização lógica proposta

```text
com.example.orderflow
├── interfaces.http
│   ├── controller
│   ├── dto
│   └── error
├── application
│   ├── service
│   ├── command
│   ├── query
│   └── port
│       ├── in
│       └── out
├── domain
│   ├── order
│   ├── catalog
│   ├── availability
│   ├── tenant
│   └── shared
└── infrastructure
    ├── persistence
    ├── identity
    ├── notification
    ├── configuration
    └── observability
```

Essa estrutura é uma proposta de pacotes, não diretórios atuais.

### Responsabilidades e regras de dependência

| Camada | Responsabilidade | Não deve fazer |
| --- | --- | --- |
| `Controller` — `interfaces.http.controller` | Borda HTTP; obter principal autenticado e tenant do contexto confiável; validar formato e autorização inicial; traduzir HTTP para comandos/casos de uso. | Conter regra de negócio, controlar transação ou acessar JPA diretamente. |
| `DTO` — `interfaces.http.dto` | Contratos explícitos, fechados e allowlist de entrada/saída; validação estrutural; compatibilidade de API. | Ser entidade de domínio/JPA; aceitar tenant, papel, ator, estado ou total como autoridade não verificada do cliente. |
| `Service / Application` — `application` | Implementar casos de uso, orquestrar ports, transações, idempotência e publicação de resultados. | Conter detalhes de protocolo, SQL ou SDK específico de fornecedor. |
| `Domain` — `domain` | Agregados e regras puras de pedido, catálogo, disponibilidade, capacidade, preço e máquina de estados. | Importar Spring, JPA, HTTP, banco ou SDK externo. |
| `Repository` — `application.port.out` | Definir interfaces de persistência e consultas necessárias aos casos de uso; não expor modelos JPA ao domínio. | Ser implementação acoplada a um banco dentro do domínio. |
| `Infrastructure` — `infrastructure` | Implementar ports com PostgreSQL/JDBC e Flyway; integrar identidade, notificações e serviços externos por adapters. | Ser chamada diretamente pelo Controller para contornar os casos de uso. |

O fluxo de dependência permitido é: `Controller → Application → Domain/Ports`; adapters de `Infrastructure` implementam as portas usadas por `Application`. `Domain` não depende das outras camadas. Nos fluxos implementados, pedido, itens e evento inicial, assim como transições e seus eventos, são persistidos na mesma transação local.

## 2. Diagrama de componentes

O diagrama representa a arquitetura alvo e inclui integrações ainda planejadas. Os adapters existentes usam JDBC, não JPA; o adapter de pagamentos está deliberadamente fora do fluxo do MVP, conforme `SPEC.md`.

```mermaid
flowchart LR
    CLIENTE[CLIENTE]
    ATENDENTE[ATENDENTE]
    ADMIN[ADMIN]

    subgraph EDGE["interfaces.http — borda"]
        AUTH[Identity filter / tenant context]
        CTRL[Controllers]
        DTO[Request / response DTOs]
        ERR[Central error mapper]
        AUTH --> CTRL
        DTO --> CTRL
        CTRL --> ERR
    end

    subgraph APP["application — casos de uso"]
        CREATE[CreateScheduledOrderService]
        CONFIRM[ConfirmOrderService]
        CANCEL[CancelOrderService]
        AVAIL[AvailabilityQueryService]
        ADMINUC[ManageCatalogAndAvailabilityService]
        PORTS[Repository and service ports]
    end

    subgraph DOMAIN["domain — regras independentes"]
        ORDER[Order aggregate]
        STATE[OrderStateMachine]
        SLOT[AvailabilitySlot and capacity policy]
        CATALOG[CatalogItem and pricing rules]
        TENANT[TenantPolicy]
    end

    subgraph INFRA["infrastructure — adapters"]
        JDBC[PostgreSQL/JDBC adapters]
        MIG[Flyway migrations]
        IDP[Identity provider adapter]
        NOTIFY[Notification adapter]
        PG[(PostgreSQL)]
        SECRETS[Secret manager]
    end

    CLIENTE --> AUTH
    ATENDENTE --> AUTH
    ADMIN --> AUTH
    CTRL --> CREATE
    CTRL --> CONFIRM
    CTRL --> CANCEL
    CTRL --> AVAIL
    CTRL --> ADMINUC
    CREATE --> ORDER
    CREATE --> SLOT
    CREATE --> CATALOG
    CONFIRM --> STATE
    CANCEL --> STATE
    ADMINUC --> TENANT
    CREATE --> PORTS
    CONFIRM --> PORTS
    CANCEL --> PORTS
    AVAIL --> PORTS
    ADMINUC --> PORTS
    JDBC -. implements .-> PORTS
    JDBC --> PG
    MIG --> PG
    AUTH --> IDP
    NOTIFY --> SECRETS
```

`NOTIFY`, `IDP` e `SECRETS` ainda não têm adapters de produção. A escolha de provedor de identidade, serviço de segredo e canal de notificação depende de decisão operacional. As rotas existentes falham fechadas sem principal confiável; a validação de tokens/IdP de produção segue pendente.

## 3. Diagrama de caso de uso

Visão funcional derivada de `SPEC.md`; não representa telas e inclui casos de uso ainda planejados.

```mermaid
flowchart LR
    CLIENTE([CLIENTE])
    ATENDENTE([ATENDENTE])
    ADMIN([ADMIN])

    subgraph ORDERFLOW["Orderflow — casos de uso"]
        BROWSE([Consultar catálogo e horários])
        CREATE([Criar pedido agendado])
        TRACK([Acompanhar pedido e histórico])
        CHANGE([Alterar ou cancelar pedido próprio])
        CONFIRM([Confirmar pedido])
        PREPARE([Iniciar preparação e concluir])
        OPERATE([Consultar fila do tenant])
        ACCESS([Administrar acessos do tenant])
        CATALOG([Manter catálogo])
        SLOT([Configurar capacidade e bloquear horários])
        AUDIT([Consultar histórico operacional])
    end

    CLIENTE --> BROWSE
    CLIENTE --> CREATE
    CLIENTE --> TRACK
    CLIENTE --> CHANGE
    ATENDENTE --> OPERATE
    ATENDENTE --> CONFIRM
    ATENDENTE --> PREPARE
    ATENDENTE --> AUDIT
    ADMIN --> OPERATE
    ADMIN --> ACCESS
    ADMIN --> CATALOG
    ADMIN --> SLOT
    ADMIN --> AUDIT
```

Todos os casos de uso são limitados ao tenant autorizado. `CLIENTE` não administra catálogo nem aciona transições operacionais; `ATENDENTE` não altera parâmetros de tenant; `ADMIN` não pode apagar ou reescrever eventos. As permissões precisas dependem da matriz vigente em `SPEC.md`.

## 4. Estratégia *white-label* e configuração

Não criar forks de código, condicionais por nome de cliente ou credenciais embutidas. Separar configuração operacional global de parâmetros de negócio por tenant.

| Tipo de configuração | Exemplos | Origem e controles propostos |
| --- | --- | --- |
| Infraestrutura/global | URL do banco, porta, limites globais, endereço público e flags de deploy | Variáveis de ambiente/secret manager por ambiente; validação na inicialização; sem valores secretos no Git. |
| Tenant/negócio | Horários de funcionamento, duração de faixas, `slotCapacity`, `minimumLeadTime`, modelo de operação, moeda e políticas habilitadas | Configuração persistida e validada por tenant; alterações restritas a `ADMIN`, versionadas e auditadas. Duração, capacidade e antecedência são valores informados pelo tenant, sem default global. |
| Identidade visual | Nome, logotipo, cores e textos | Configuração de apresentação escopada ao tenant; nunca usada como autorização. |
| Integrações | Canal de notificação, provedor habilitado e identificadores de conta | Banco armazena somente seleção permitida e referência opaca do segredo; credenciais residem em secret manager e são injetadas no adapter. |

### Resolução e aplicação da configuração

1. Obter o tenant do principal autenticado ou de domínio validado e vinculado à identidade; nunca confiar isoladamente em header/body.
2. Carregar somente a configuração ativa desse tenant e validar versão, limites, fuso horário e parâmetros obrigatórios.
3. Calcular horários candidatos no domínio cruzando semana de funcionamento, bloqueios, antecedência e ocupação; não usar apenas a disponibilidade exibida anteriormente pelo cliente.
4. Registrar no pedido a versão/valores relevantes à decisão (por exemplo, faixa, preço, moeda e versão de política), sem permitir que alteração futura de configuração reescreva pedido existente.
5. Se configuração obrigatória estiver ausente ou inválida, falhar de forma explícita e segura; não cair em um default permissivo.

Variáveis de ambiente são apropriadas para configuração do deploy e segredos globais, não para manter uma cópia diferente de cada tenant no código ou no container. Segredos de gateway não devem ser persistidos em texto claro na configuração do tenant. O MVP atual não inclui gateways de pagamento nem deve movimentar fundos.

## 5. Concorrência e integridade

### Reserva de horário e estoque

Uma consulta de disponibilidade é informativa; somente a transação de criação confirma a vaga. O banco é a autoridade final. Fazer “consultar capacidade e depois inserir” sem sincronização permite que duas requisições ocupem a última vaga.

Estratégia implementada:

1. Iniciar transação PostgreSQL e derivar tenant/autorização do contexto confiável.
2. Quando a faixa ainda não tiver uma linha persistida, bloquear `company` com `SELECT ... FOR UPDATE`, verificar novamente e materializar `availability_slot`. Esse lock só protege a criação inicial da linha.
3. Reservar capacidade pela atualização condicional atômica de `availability_slot.reserved_count`, incrementando somente quando `reserved_count < capacity` e não houver bloqueio sobreposto. Somente uma linha atualizada confirma a vaga; zero linhas resulta em `409 SLOT_UNAVAILABLE` sem pedido parcial. Esta é a estratégia registrada em [ADR-0002](../adr/ADR-0002-controle-de-concorrencia-em-agendamentos.md).
4. Se houver estoque limitado por item, aplicar a mesma verificação atômica às linhas de inventário. Controle de estoque por item não está fechado no `SPEC.md`; não assumir que qualquer catálogo é inventário.
5. Validar funcionamento, antecedência, bloqueio, capacidade, estado do item e preço no fluxo transacional. Não confiar na disponibilidade ou preço informados pelo cliente.
6. Gravar reserva, pedido `PENDENTE`, itens-snapshot e evento inicial na mesma transação. Commit torna todos os efeitos locais visíveis; qualquer falha faz rollback de todos.
7. Em cancelamento ou alteração de faixa, liberar/reservar capacidade na mesma transação e somente uma vez. Ao bloquear duas faixas na alteração, obter locks em ordem estável para reduzir deadlocks.

O contador reduz a decisão de capacidade a uma escrita atômica localizada, mas exige que todas as rotas de reserva/liberação respeitem o protocolo e que divergências sejam reconciliadas. Para agregados de pedido já criados, a versão (`version`) protege transições concorrentes. Alterações de pedido e faixa ainda não estão implementadas.

O fluxo usa a transação padrão do Spring/JDBC e lock/atualização condicional focados no tenant/slot; não impõe `SERIALIZABLE` a toda operação. A disputa da última vaga foi validada com PostgreSQL 17 descartável. Não repetir automaticamente conflito de negócio com dados antigos.

### Respostas a conflitos

Retornar `409 Conflict` para conflito de domínio esperado:

- última vaga ocupada entre consulta e gravação: `SLOT_UNAVAILABLE`;
- faixa bloqueada ou sem capacidade no momento da reserva: código de conflito estável correspondente;
- versão do pedido divergente: `ORDER_VERSION_CONFLICT`;
- transição não permitida: `ORDER_INVALID_TRANSITION`;
- mesma chave de idempotência com payload diferente: conflito.

A tentativa perdedora não deve criar pedido parcial nem reservar estoque/capacidade. Requisições repetidas com a mesma chave e payload equivalente retornam o resultado previamente registrado, conforme retenção de idempotência a definir. Erro operacional de banco (indisponibilidade, timeout não caracterizado como conflito de negócio) não deve ser mascarado como `409`.

### Integrações externas

Não chamar notificação, IdP ou provedor externo dentro da transação que reserva a faixa. O estado local só é confirmado depois do commit. Se notificações forem necessárias, usar entrega pós-commit e, quando a garantia de entrega se tornar requisito, avaliar outbox com retry e idempotência. Pagamento/custódia está fora do MVP atual.

## 6. Tratamento centralizado de erros

`ApiExceptionHandler` já converte erros de validação, autorização e conflito de domínio em envelope uniforme conforme [API.md](../../API.md). Cobertura de sanitização, observabilidade e alguns erros operacionais continua sujeita a validação.

Formato de resposta proposto:

```json
{
  "timestamp": "2026-01-01T12:00:00Z",
  "status": 409,
  "code": "SLOT_UNAVAILABLE",
  "message": "A faixa de horário não está mais disponível.",
  "path": "/api/v1/orders",
  "fieldErrors": [],
  "traceId": "identificador-de-correlacao"
}
```

| HTTP | Uso |
| --- | --- |
| `400` | Formato, parâmetro ou validação de entrada inválidos. |
| `401` / `403` | Identidade ausente/inválida ou ação não autorizada. |
| `404` | Recurso inexistente ou fora do escopo visível ao ator. |
| `409` | Capacidade/slot disputado, versão concorrente ou transição inválida. |
| `429` | Limite de requisições excedido, se configurado no edge/aplicação. |
| `503` | Dependência necessária temporariamente indisponível. |
| `500` | Falha inesperada, com mensagem genérica e correlação. |

`message` é seguro para o usuário; `fieldErrors` não ecoa valores sensíveis. Stack trace, SQL, credenciais, host interno, payload de integração e dados de outro tenant nunca são retornados. Detalhes técnicos ficam em logs com acesso restrito, associados a `traceId`, com PII minimizada. Não converter timeout ou resultado incerto de persistência em sucesso.

## 7. Sequência crítica — criação e confirmação

Fluxo de criação implementado; o caminho de confirmação operacional também existe. A confirmação é separada da reserva e não exige pagamento no MVP documentado.

```mermaid
sequenceDiagram
    actor CLIENTE
    actor ATENDENTE
    participant Edge as ReverseProxy / Auth
    participant Controller as OrderController
    participant Create as CreateScheduledOrderService
    participant Availability as AvailabilityRepository
    participant Catalog as CatalogRepository
    participant Domain as Order / AvailabilityPolicy
    participant DB as PostgreSQL
    participant Confirm as ConfirmOrderService

    CLIENTE->>Edge: HTTPS: criar pedido agendado
    Edge->>Controller: identidade e tenant verificados
    Controller->>Controller: validar DTO e permissão
    Controller->>Create: executar CreateScheduledOrder
    Create->>Catalog: validar itens/preços no tenant
    Create->>Availability: iniciar transação e reservar faixa
    Availability->>DB: bloquear faixa / atualização condicional
    DB-->>Availability: capacidade disponível ou conflito
    alt faixa disponível
        Create->>Domain: validar regras e criar estado inicial
        Create->>DB: gravar pedido, snapshots e OrderEvent
        DB-->>Create: commit atômico
        Create-->>Controller: pedido PENDENTE
        Controller-->>CLIENTE: 201 Created
    else faixa cheia/bloqueada
        Availability-->>Create: SLOT_UNAVAILABLE
        Create-->>Controller: conflito de domínio
        Controller-->>CLIENTE: 409 Conflict, sem gravação parcial
    end

    ATENDENTE->>Edge: HTTPS: confirmar pedido
    Edge->>Controller: identidade e tenant verificados
    Controller->>Confirm: executar ConfirmOrder
    Confirm->>DB: carregar pedido e validar tenant/version
    Confirm->>Domain: PENDENTE para CONFIRMADO
    Domain-->>Confirm: transição permitida
    Confirm->>DB: atualizar estado e gravar OrderEvent na mesma transação
    DB-->>Confirm: commit
    Confirm-->>Controller: pedido CONFIRMADO
    Controller-->>ATENDENTE: 200 OK
```

Na implementação, validação de horário e reserva ocorrem na transação do caso de uso; a atualização condicional arbitra a capacidade, enquanto pedido, snapshots e evento inicial são persistidos antes do commit. A API usa DTOs próprios e adapters JDBC. O caminho da confirmação rejeita transição concorrente ou inválida sem perder histórico.

## 8. Implantação alvo

O desenho abaixo é uma topologia de produção `[Planejado]`, não a configuração atual. Hoje não há container da aplicação, proxy HTTPS, banco gerenciado ou backup definido; o Compose local contém somente PostgreSQL.

```mermaid
flowchart TB
    USERS[Clientes e operadores]
    DNS[DNS]
    EDGE[WAF / Reverse Proxy<br/>HTTPS TLS :443]
    APP[Orderflow Application Container<br/>stateless replicas]
    DB[(PostgreSQL gerenciado<br/>rede privada)]
    SECRET[Secret Manager]
    BACKUP[Backup agendado<br/>criptografado / PITR]
    OBJECT[(Storage de backup<br/>isolado e imutável)]
    OBS[Logs, métricas e alertas]
    IDP[Identity Provider]

    USERS --> DNS --> EDGE --> APP
    APP --> DB
    APP -. credenciais .-> SECRET
    APP -. autenticação .-> IDP
    DB --> BACKUP --> OBJECT
    APP --> OBS
    EDGE --> OBS
```

### Princípios de implantação

- Terminar TLS no proxy confiável, aplicar HTTPS e encaminhar à aplicação somente headers de proxy confiáveis.
- Não publicar PostgreSQL na internet; restringir rede e credenciais à aplicação/migration.
- Executar container da aplicação sem privilégios elevados, sem segredos na imagem e com configuração injetada em runtime.
- Separar identidade/role da aplicação da role de migration; conceder somente permissões necessárias.
- Criptografar backups, manter cópia fora do domínio de falha primário e testar restauração, não apenas criação do arquivo.
- Definir RPO, RTO, retenção, monitoramento e rollout/rollback antes de produção; estes valores não estão especificados.

## 9. Riscos técnicos e mitigações

| Risco | Impacto | Mitigação arquitetural / condição de saída |
| --- | --- | --- |
| Overbooking na última vaga ou em estoque concorrente | Pedidos impossíveis de atender, perda financeira/reputacional | Reserva atômica no banco, lock/condição por faixa e inventário, transação única, `409` determinístico e testes concorrentes repetíveis. |
| Identidade/tenant ainda sem mecanismo definido | IDOR, exposição ou alteração cross-tenant | Escolher IdP e fluxo de tenant antes de liberar endpoints; tenant derivado de principal/domínio verificado; testes de isolamento por perfil; avaliar RLS como defesa adicional. |
| Valores de capacidade, antecedência e cancelamento indefinidos | Implementação incompatível com operação real | Validar parâmetros operacionais do `SPEC.md` e versionar política por tenant antes de liberar produção. Não usar defaults permissivos silenciosos. |
| Configuração *white-label* inconsistente ou insegura | Regras divergentes, acesso indevido ou falha de operação por tenant | Schema/configuração validada e versionada, segregação por tenant, snapshots necessários e credenciais somente em secret manager. |
| Acoplamento de regra ao framework ou gateway | Testes difíceis e customizações frágeis | Domínio sem dependência de framework; contratos de ports/adapters; testes unitários de máquina de estados e políticas. |
| Edição de pedido durante concorrência ou retry | Sobrescrita de confirmação/cancelamento e duplicação de reservas | Controle otimista de versão para pedido, idempotência, lock de faixas envolvidas e eventos append-only na mesma transação. |
| Schema parcial e migrations aditivas em evolução | Drift entre ambientes ou perda de dados futura | Manter migrations versionadas, não editar migration aplicada em ambiente compartilhado e testar banco vazio/upgrade; validar decisões pendentes do `SPEC.md` antes de ampliar o schema. |
| Falha entre commit e notificação | Usuário não recebe atualização, ou notificações duplicadas | Notificação pós-commit; caso necessário, outbox e consumer idempotente. Não tornar notificação condição dentro da transação de reserva. |
| Escopo financeiro ser introduzido implicitamente | Dupla cobrança, custódia irregular, reconciliação incompleta | Manter pagamento/custódia fora do MVP atual; exigir decisão de produto/jurídico, provedor, auditoria e ADR antes de qualquer movimentação. |
| Deploy sem TLS, backup ou restauração validada | Exposição de dados e indisponibilidade prolongada | Implantação privada com proxy HTTPS, secret manager, backups protegidos, testes de restauração e critérios de RPO/RTO aprovados. |
| Perfil de carga e metas de disponibilidade desconhecidos | Degradação em horários de pico ou custo excessivo | Definir perfil por tenant, executar teste de carga com contenção real e observar filas/locks antes de dimensionar ou escalar. |

## 10. Por que fizemos assim

O monólito modular reduz o custo operacional inicial, enquanto a separação `Controller → Application → Domain → Ports` preserva a possibilidade de testar regras e trocar adapters sem espalhar dependências de Spring, JPA ou fornecedor. O custo é exigir disciplina de fronteira e testes arquiteturais para evitar que camadas virem apenas organização nominal.

Para horários disputados, um lock localizado na faixa ou uma atualização condicional atômica é mais simples de explicar e verificar do que serializar todas as transações do sistema. Isso concentra espera apenas em pedidos que disputam o mesmo recurso; o trade-off é contenção naquele slot e a necessidade de definir corretamente a entidade/linha que representa a capacidade. O controle otimista continua apropriado para alterações de pedidos já existentes, mas não substitui a reserva atômica da última vaga.

Por fim, configuração de tenant no banco permite white-label sem forks, enquanto ambiente/secret manager mantém configuração de deploy e credenciais fora do código. Essa separação adiciona versionamento, validação e operações de segredo, mas evita hardcoding e reduz o risco de uma política de cliente afetar outro tenant.
