# API — Contrato de integração

## Estado

Há Controllers, DTOs, tratamento de erro e principal confiável na aplicação. Criação e detalhe de pedidos, listagem e transições estão implementados; o IdP de produção ainda não foi escolhido. As rotas abaixo indicam seu estado individual e não constituem promessa de disponibilidade em produção.

## Padrões propostos

- REST/JSON, prefixo versionado `/api/v1`; mudanças incompatíveis exigem versão ou estratégia de depreciação aprovada.
- Autenticação: ainda não escolhida. O alvo é identidade autenticada (por exemplo, OIDC) com tenant e permissões confiáveis. Não aceitar `tenantId` do cliente como prova de autorização.
- DTOs explícitos de entrada/saída; nunca serializar entidades JPA ou objetos internos.
- Datas ISO 8601 em UTC; moeda explícita ISO 4217; valores monetários serializados como string decimal.
- Lista: `page` base zero, `size` com máximo configurado e filtros allowlisted; ordenação estável por `createdAt` decrescente com desempate por ID.
- `Idempotency-Key` para criação continua `[Planejado]`; escopo, retenção e política de replay aguardam decisão de produto.
- `404` para recurso ausente ou fora do escopo visível, evitando confirmar existência cross-tenant.

## Endpoints de pedido

As permissões usam o principal e a associação ativa ao tenant. O IdP e a validação de token em produção continuam `[Planejado]`.

| Método e rota | Permissão proposta | Entrada → saída | Resultado |
| --- | --- | --- | --- |
| `GET /api/v1/health` | Público ou restrito à infraestrutura, a decidir | Sem DTO de negócio → estado sanitizado | `200` ou `503`; rota ainda não existe. |
| `POST /api/v1/orders` | `CLIENTE` associado e ativo no tenant | `CreateOrderRequest` → `OrderResponse` | Implementado: `201 Created`, `Location`; `409 SLOT_UNAVAILABLE` se a capacidade se esgotar. |
| `GET /api/v1/orders/{orderId}` | Dono do pedido ou operador/admin do mesmo tenant | `OrderResponse` | Implementado: `200`; `404` para inexistente ou fora do escopo. |
| `GET /api/v1/orders` | Operador/admin do tenant; comprador vê apenas próprios | parâmetros de paginação/filtro → resposta paginada | Implementado: `200`. |
| `GET /api/v1/orders/{orderId}/events` | Dono autorizado, operador/admin do tenant | eventos paginados | `[Planejado]`; histórico sem mutação. |
| `POST /api/v1/orders/{orderId}/transitions` | Operador/admin; cancelamento pode ser solicitado pelo comprador | `TransitionOrderRequest` → `OrderResponse` | Implementado: `200`; `409` para transição inválida/versão concorrente. |

## Endpoints financeiros candidatos

Ainda requerem aprovação do produto, provedor e avaliação legal; não são um compromisso de implementação:

| Método e rota candidata | Permissão proposta | DTOs | Observação |
| --- | --- | --- | --- |
| `POST /api/v1/orders/{orderId}/escrow/funding-intents` | Comprador autorizado no pedido | `CreateFundingIntentRequest` → `EscrowResponse` | Não recebe dados de cartão; adapter inicia intenção no provedor. |
| `GET /api/v1/orders/{orderId}/escrow` | Dono autorizado ou operador com acesso limitado | `EscrowResponse` | Não expõe dados sensíveis do provedor. |
| `POST /api/v1/orders/{orderId}/escrow/release` | Serviço/cargo financeiro autorizado, possivelmente dupla aprovação | `EscrowCommandRequest` → `EscrowResponse` | Só após critério de conclusão e idempotência. |
| `POST /api/v1/orders/{orderId}/escrow/refunds` | Serviço/cargo financeiro autorizado | `RefundRequest` → `EscrowResponse` | Estorno compensatório sujeito ao estado e ao provedor. |
| `POST /api/v1/webhooks/{provider}` | Provedor autenticado por assinatura/segredo rotacionável | payload específico do adapter → `WebhookAck` | Validar assinatura, timestamp, replay e idempotência; payload não é DTO público de cliente. |

## DTOs propostos

### Criar pedido — `CreateOrderRequest` (implementado)

```json
{
  "scheduledStartAt": "2026-01-01T12:00:00Z",
  "items": [
    {
      "productId": "2a2eb97f-2022-4e49-8b12-7aedb08da7f5",
      "quantity": 2
    }
  ]
}
```

Tenant, ator, estado, moeda e valores monetários não são aceitos do cliente. O servidor consulta itens ativos do tenant e calcula preços/subtotais a partir do catálogo. A criação exige que os itens tenham uma única moeda e que o horário corresponda ao funcionamento e à antecedência configurada. Idempotência continua `[Planejado]`.

### Pedido — `OrderResponse` (implementado)

```json
{
  "id": "a1b22c33-4455-4666-8777-8899aabbccdd",
  "orderNumber": "OF-a1b22c33-4455-4666-8777-8899aabbccdd",
  "status": "PENDENTE",
  "scheduledStartAt": "2026-01-01T12:00:00Z",
  "scheduledEndAt": "2026-01-01T12:30:00Z",
  "currency": "BRL",
  "subtotal": "20.00",
  "total": "20.00",
  "items": [
    {
      "productId": "2a2eb97f-2022-4e49-8b12-7aedb08da7f5",
      "sku": "item-001",
      "name": "Snapshot do nome",
      "quantity": 2,
      "unitPrice": "10.00",
      "lineTotal": "20.00"
    }
  ],
  "version": 0,
  "createdAt": "2026-01-01T12:00:00Z",
  "updatedAt": "2026-01-01T12:00:00Z"
}
```

IDs e valores são ilustrativos; os nomes dos campos refletem o contrato implementado. O histórico detalhado por endpoint continua `[Planejado]`.

### Transição — `TransitionOrderRequest`

```json
{
  "targetStatus": "CONFIRMADO",
  "reason": "Validado pelo operador",
  "expectedVersion": 3
}
```

Ator e tenant vêm do contexto autenticado, não do body. Exigência de `reason` é condicionada ao estado/política.

### Custódia — DTOs candidatos

```json
{
  "currency": "BRL",
  "expectedVersion": 3
}
```

Exemplo de resposta resumida:

```json
{
  "id": "b2c33d44-5566-4777-8888-99aabbccddee",
  "orderId": "a1b22c33-4455-4666-8777-8899aabbccdd",
  "status": "AWAITING_FUNDING",
  "amount": "20.00",
  "currency": "BRL",
  "providerReference": "ref-opaca",
  "updatedAt": "2026-01-01T12:01:00Z"
}
```

Campos finais e eventual `nextAction` dependem do provedor. Não incluir PAN, CVV, token privado ou payload bruto de webhook na resposta.

### Erro — envelope proposto

```json
{
  "timestamp": "2026-01-01T12:00:00Z",
  "status": 409,
  "code": "ORDER_INVALID_TRANSITION",
  "message": "A transição solicitada não é permitida.",
  "path": "/api/v1/orders/a1b22c33-4455-4666-8777-8899aabbccdd/transitions",
  "fieldErrors": [],
  "traceId": "correlacao-exemplo"
}
```

Sem stack trace, SQL, nomes internos de host, credenciais ou dados de outro tenant. `fieldErrors` deve ter estrutura estável e não ecoar valores sensíveis.

| HTTP | Uso proposto |
| --- | --- |
| `400` | JSON/parâmetro inválido e validação de campo. |
| `401` / `403` | Falta de autenticação / autorização, conforme política de não enumeração. |
| `404` | Recurso inexistente ou fora do escopo visível. |
| `409` | Transição inválida, versão concorrente ou chave idempotente reutilizada com payload diferente. |
| `429` | Rate limit aplicado. |
| `503` | Dependência necessária temporariamente indisponível. |
| `500` | Falha inesperada sanitizada, com correlação. |

Formato definitivo, códigos, semântica de `401`/`403`, paginação e exemplos precisam de revisão antes da primeira implementação.
