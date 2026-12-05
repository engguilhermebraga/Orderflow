# ARCHITECTURE — Visão técnica

## Estado atual

O repositório contém Controllers/DTOs, casos de uso, domínio, adapters JDBC, migrations V1–V3 e tratamento centralizado de erros para disponibilidade e pedidos. O principal confiável é resolvido pela aplicação, mas IdP/token de produção e integração financeira não estão configurados. Os diagramas abaixo descrevem a arquitetura alvo e componentes futuros, salvo indicação explícita de estado atual.

## Estilo arquitetural proposto

Arquitetura modular em camadas com Ports & Adapters. O núcleo de domínio não depende de Spring, JPA, HTTP nem de provedor financeiro. Cada funcionalidade deve ser entregue por fatias verticais e expor contratos explícitos.

```mermaid
flowchart LR
    C[Cliente/API consumer] --> B[Borda HTTP: Controllers e DTOs]
    B --> A[Aplicação: casos de uso]
    A --> D[Domínio: pedidos, políticas e estados]
    A --> P[Ports: persistência e integrações]
    P --> DB[Adapter PostgreSQL / JPA]
    DB --> PG[(PostgreSQL)]
    P --> PSP[Adapter de pagamento]
    PSP --> EXT[Provedor externo]
    A --> CFG[Port de configuração do tenant]
    CFG --> DB
```

### Responsabilidades

- **Borda/transporte `[Planejado]`:** Controllers REST validam protocolo e formato; DTOs de entrada aceitam somente campos permitidos; DTOs de saída expõem apenas dados aprovados. Não acessam JPA diretamente nem contêm regra de negócio.
- **Aplicação `[Planejado]`:** casos de uso coordenam autorização, transação local, idempotência e ports; convertem resultados em contratos estáveis.
- **Domínio `[Planejado]`:** entidades/valores e políticas expressam transições legais, invariantes monetárias e condições de cancelamento/liberação sem framework.
- **Infraestrutura `[Parcial/Planejado]`:** PostgreSQL está disponível no Compose; integração da aplicação, Flyway e adapters ainda não existem. Implementar repositórios e adapters de provedor atrás de interfaces substituíveis.

## Dependências verificadas

Declaradas em `pom.xml`: Java 25, Spring Boot 4.1.2, Spring Data JPA, Spring MVC, Bean Validation, Flyway com suporte PostgreSQL, driver PostgreSQL e starters de teste correspondentes. Maven Wrapper baixa Maven 3.10.0.

No ambiente local, `compose.yml` usa `postgres:17-alpine`, porta configurável ligada a loopback, volume nomeado e healthcheck `pg_isready`. Não existe container para a aplicação. `.mcp.json` configura DBHub em stdio com `ORDERFLOW_MCP_DSN` e ferramenta `search_objects`; isso não é parte do runtime da aplicação nem substitui permissões PostgreSQL.

## Fluxo entre pedido e custódia

Fluxo proposto `[Planejado]`:

```mermaid
sequenceDiagram
    actor Comprador
    participant API as Borda HTTP
    participant UC as Caso de uso
    participant Dom as Domínio
    participant DB as PostgreSQL
    participant PSP as Adapter/provedor
    Comprador->>API: Criar pedido
    API->>UC: DTO validado + identidade confiável
    UC->>Dom: Validar itens, política e estado inicial
    UC->>DB: Gravar pedido, snapshots e evento inicial
    DB-->>UC: Commit
    UC-->>Comprador: Pedido PENDENTE
    UC->>PSP: Criar intenção idempotente (fora da transação DB)
    PSP-->>UC: Referência/resultado do provedor
    PSP-->>API: Notificação autenticada (fluxo futuro)
    API->>UC: Validar e reconciliar evento financeiro
    UC->>DB: Registrar evento financeiro
```

O desenho acima é uma proposta, não um fluxo executável no estado atual. Pedido e custódia mantêm máquinas de estado separadas. A aplicação não deve afirmar recebimento de fundos sem confirmação autenticada do provedor. Para integrar efeitos externos confiavelmente, avaliar outbox/reconciliação; não manter uma transação do banco aberta durante chamadas de rede.

## Parametrização *white-label*

Proposta `[Planejado]`: resolver o tenant a partir de domínio/identidade confiável e carregar configuração validada e versionada (marca, opções habilitadas e política). A política é entrada de domínio com versão; conteúdo visual não controla autorização. Snapshots de preço, moeda, itens e versão de política usados em um pedido não mudam com edições posteriores. Evitar forks e regras específicas de cliente embutidas em código.

Formato de armazenamento (colunas relacionais versus JSONB versionado), origem do contexto de tenant e cache/propagação de mudanças ainda precisam de decisão.

## Erros e observabilidade

Tratamento centralizado ainda não existe. Alvo `[Planejado]`: mapear erro de validação, não encontrado, autorização, conflito de estado/versão e falha inesperada para envelope uniforme; retornar códigos estáveis e `traceId`, sem stack trace, SQL, tokens ou detalhes de infraestrutura. Registrar detalhes técnicos com acesso restrito e dados minimizados. Erros de provedor devem preservar resultado ambíguo para reconciliação, não converter incerteza em sucesso nem em estorno automático.

## Regras estruturais

- Transições e gravação do evento correspondente ocorrem na mesma transação PostgreSQL.
- Cada recurso é carregado e autorizado no escopo do tenant; identificadores imprevisíveis não substituem autorização.
- DTOs de API não são entidades JPA/domínio.
- Migrations aplicadas em ambientes compartilhados são append-only; correções entram em nova migration.
- Integrações externas são adapters; nenhuma credencial de provedor ou regra de cliente é hardcoded.
- A arquitetura ainda não tem pacotes ou camadas implementados; as regras são orientações para a evolução.
