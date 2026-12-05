# API — Contrato REST do Orderflow

## Status e escopo

Este contrato é derivado de [SPEC.md](../../SPEC.md), [ARCHITECTURE.md](../architecture/ARCHITECTURE.md) e [DATA_MODEL.md](../architecture/DATA_MODEL.md). Nesta fatia estão implementados `POST /api/v1/orders`, `GET /api/v1/orders/{orderId}`, `GET /api/v1/orders` e `POST /api/v1/orders/{orderId}/transitions`, com DTOs próprios e escopo de tenant. A consulta de eventos e CRUD/listagem do catálogo continuam planejados.

Ainda não há integração de autenticação/IdP: a API exige um `OrderflowPrincipal` confiável no contexto Spring Security e falha fechada quando ausente. Custódia registra somente intenções internas pendentes; não há rotas financeiras, provedor, liquidação ou movimentação de fundos.

## 1. Convenções gerais

### URL, versão e mídia

- Base de produção: `https://{api-host}/api/v1`.
- Base local depende da porta definida para a aplicação; o repositório ainda não configura uma porta HTTP.
- O prefixo `/api/v1` é a versão do contrato. Mudança incompatível exige nova versão de rota ou estratégia explícita de depreciação.
- Requests e responses usam `application/json; charset=utf-8`; não expor entidades JPA ou modelos internos.
- JSON usa `camelCase`. Nomes de recursos nas rotas são plurais (`orders`, `products`, `users`).
- Campos desconhecidos ou não autorizados não podem alterar estado, preço, tenant, ator ou papel. Requests usam DTOs fechados por operação.

### Datas, moeda e paginação

- Instantes são ISO-8601 em UTC, por exemplo `2026-12-03T15:30:00Z`. Faixas locais são calculadas no fuso IANA do tenant e retornadas como instantes UTC.
- Datas de calendário usadas para configuração semanal seguem o fuso do tenant e são identificadas como datas/horários locais; não são convertidas silenciosamente como UTC.
- Valores monetários são strings decimais (`"49.90"`) e sempre acompanham `currency` ISO 4217.
- Listagens aceitam `page` (base zero), `size` e `sort`.
  - Default proposto: `page=0`, `size=20`; máximo proposto `size=100`.
  - `sort` aceita apenas campos allowlistados por recurso e a forma `campo,asc|desc`.
  - Ordenação padrão estável: data de criação decrescente com desempate por identificador.
  - Limites e allowlist são propostas e devem ser congelados antes da implementação.

Envelope de paginação:

```json
{
  "items": [],
  "page": 0,
  "size": 20,
  "totalElements": 0,
  "totalPages": 0
}
```

### Cabeçalhos

| Cabeçalho | Obrigatoriedade | Uso |
| --- | --- | --- |
| `Authorization: Bearer <access-token>` | Obrigatório no contrato | A validação OIDC/OAuth 2.0 ainda não está configurada. As rotas implementadas exigem um `OrderflowPrincipal` já autenticado no contexto Spring Security e respondem `401` sem ele. |
| `Content-Type: application/json` | Obrigatório quando houver body JSON | Tipo do request. |
| `Accept: application/json` | Obrigatório | Formato de resposta. |
| `Idempotency-Key` | Ainda não suportado pelas rotas implementadas | Planejado para comandos futuros. A transição de pedido usa `expectedVersion` e não aceita replay idempotente por chave nesta fatia. |
| `X-Correlation-ID` | Opcional na entrada; sempre fornecido na resposta por `traceId` | Correlação operacional. Se ausente, o servidor gera um identificador. |

Não há `X-Tenant-ID` confiável: o tenant é derivado do principal autenticado e/ou domínio validado no servidor. Nunca aceitar tenant informado no body/header como autorização.

## 2. Autenticação e autorização

### Autenticação proposta

- O cliente obtém um access token do IdP escolhido e o envia no header `Authorization`.
- O Orderflow valida assinatura, issuer, audience e validade do token; o IdP e seus parâmetros ainda precisam ser escolhidos.
- Login, emissão/renovação de token, recuperação de senha e logout pertencem ao IdP. Não há endpoints locais de senha ou token definidos.
- O tenant e o usuário autenticado devem ser vinculados a uma associação ativa; o papel é `CLIENTE`, `ATENDENTE` ou `ADMIN`.
- Token ausente/inválido resulta em `401`; identidade autenticada sem permissão resulta em `403`. Para recursos fora do escopo visível, usar `404` para não confirmar existência cross-tenant.

### Matriz de autorização por rota

| Recurso/rota | `CLIENTE` | `ATENDENTE` | `ADMIN` |
| --- | --- | --- | --- |
| `GET /auth/me` | Própria identidade e tenant | Própria identidade e tenant | Própria identidade e tenant |
| `/users` | Sem acesso administrativo | Sem acesso administrativo | Gerencia membros do próprio tenant |
| `GET /products`, `GET /categories`, `GET /availability` | Leitura no próprio tenant | Leitura no próprio tenant | Leitura no próprio tenant |
| Escrita em `/products`, `/categories` | Não | Não | Sim, no próprio tenant |
| Configuração/bloqueio de horários `/admin/*` | Não | Não | Sim, no próprio tenant |
| `POST /orders` | Cria para si | Criação delegada se habilitada e auditada | Criação delegada auditada |
| `GET /orders`, `GET /orders/{id}`, `/events` | Apenas próprios | Pedidos do tenant | Pedidos do tenant |
| `PATCH /orders/{id}` | Pedido próprio dentro das regras e prazo | Correção operacional permitida, auditada | Correção administrativa permitida, auditada |
| `POST /orders/{id}/transitions` | Somente cancelamento próprio elegível | Confirma, inicia preparação, conclui e cancela conforme regra | Cancelamento/intervenção conforme política; sem executar transições operacionais comuns |
| Pagamentos/custódia | Não disponível na v1 | Não disponível na v1 | Não disponível na v1 |

Todas as ações continuam subordinadas ao estado e prazo de cancelamento definidos em `SPEC.md`; RBAC não autoriza transição proibida.

## 3. Contrato padronizado de erros

Todas as falhas usam `ApiErrorResponse`. A resposta não expõe stack trace, SQL, classe interna, host privado, token, segredo ou dados de outro tenant.

```json
{
  "timestamp": "2026-12-03T15:30:00Z",
  "status": 409,
  "code": "SLOT_UNAVAILABLE",
  "message": "A faixa de horário não está mais disponível.",
  "path": "/api/v1/orders",
  "fieldErrors": [],
  "traceId": "01JEXEMPLO8D3A"
}
```

`fieldErrors` usa o formato:

```json
[
  {
    "field": "items[0].quantity",
    "code": "INVALID_VALUE",
    "message": "A quantidade deve ser maior que zero."
  }
]
```

| HTTP | `code` padrão | Quando usar |
| --- | --- | --- |
| `400 Bad Request` | `VALIDATION_ERROR` | JSON malformado, parâmetro inválido ou DTO que não atende ao contrato. |
| `401 Unauthorized` | `UNAUTHENTICATED` | Token ausente, inválido ou expirado. |
| `403 Forbidden` | `FORBIDDEN` | Usuário autenticado sem papel/permissão para a ação. |
| `404 Not Found` | `RESOURCE_NOT_FOUND` | Recurso inexistente ou fora do escopo visível ao ator. |
| `409 Conflict` | Código de domínio | Faixa indisponível, versão divergente, transição inválida, duplicidade ou replay idempotente com payload diferente. |
| `500 Internal Server Error` | `INTERNAL_ERROR` | Falha inesperada; mensagem genérica e `traceId` para suporte. |

Exemplos de erros principais:

**400 — validação**

```json
{
  "timestamp": "2026-12-03T15:30:00Z",
  "status": 400,
  "code": "VALIDATION_ERROR",
  "message": "A requisição contém campos inválidos.",
  "path": "/api/v1/orders",
  "fieldErrors": [
    {
      "field": "items[0].quantity",
      "code": "INVALID_VALUE",
      "message": "A quantidade deve ser maior que zero."
    }
  ],
  "traceId": "01JEXEMPLO8D3A"
}
```

**401 — token ausente ou inválido**

```json
{
  "timestamp": "2026-12-03T15:30:00Z",
  "status": 401,
  "code": "UNAUTHENTICATED",
  "message": "Autenticação necessária.",
  "path": "/api/v1/auth/me",
  "fieldErrors": [],
  "traceId": "01JEXEMPLO8D3B"
}
```

**403 — papel sem permissão**

```json
{
  "timestamp": "2026-12-03T15:30:00Z",
  "status": 403,
  "code": "FORBIDDEN",
  "message": "Você não tem permissão para executar esta ação.",
  "path": "/api/v1/admin/operating-configuration",
  "fieldErrors": [],
  "traceId": "01JEXEMPLO8D3C"
}
```

**404 — recurso ausente ou fora do tenant**

```json
{
  "timestamp": "2026-12-03T15:30:00Z",
  "status": 404,
  "code": "RESOURCE_NOT_FOUND",
  "message": "O recurso solicitado não foi encontrado.",
  "path": "/api/v1/orders/7d4a0f35-8275-4fde-89fb-c7b3b06b9e11",
  "fieldErrors": [],
  "traceId": "01JEXEMPLO8D3D"
}
```

**409 — conflito de capacidade ou estado**

```json
{
  "timestamp": "2026-12-03T15:30:00Z",
  "status": 409,
  "code": "SLOT_UNAVAILABLE",
  "message": "A faixa de horário não está mais disponível.",
  "path": "/api/v1/orders",
  "fieldErrors": [],
  "traceId": "01JEXEMPLO8D3E"
}
```

**500 — falha inesperada**

```json
{
  "timestamp": "2026-12-03T15:30:00Z",
  "status": 500,
  "code": "INTERNAL_ERROR",
  "message": "Não foi possível concluir a solicitação.",
  "path": "/api/v1/orders",
  "fieldErrors": [],
  "traceId": "01JEXEMPLO8D3F"
}
```

## 4. DTOs comuns

Os contratos de disponibilidade e configuração de agenda abaixo correspondem à implementação desta fatia; os demais exemplos continuam sendo referência para funcionalidades futuras.

### `PageResponse<T>`

```json
{
  "items": [],
  "page": 0,
  "size": 20,
  "totalElements": 0,
  "totalPages": 0
}
```

### `AuthContextResponse`

```json
{
  "user": {
    "id": "1e27bff3-6104-4628-b2c0-25e99045c411",
    "displayName": "Marina Costa"
  },
  "company": {
    "id": "8b4ef4c9-f68d-4c4a-9481-210bca09a6df",
    "name": "Ateliê Central"
  },
  "role": "CLIENTE"
}
```

### `UserMembershipResponse`

```json
{
  "userId": "1e27bff3-6104-4628-b2c0-25e99045c411",
  "displayName": "Marina Costa",
  "email": "marina@example.test",
  "role": "CLIENTE",
  "status": "ACTIVE",
  "version": 1
}
```

### `CategoryResponse` e `ProductResponse`

```json
{
  "id": "20b6192f-62f4-4f4f-8782-a82367df8836",
  "slug": "ceramica",
  "name": "Cerâmica",
  "description": "Peças artesanais",
  "active": true,
  "version": 1
}
```

```json
{
  "id": "46103ed0-9f42-4f3d-b8ad-2fa454c9e6d4",
  "sku": "CANECA-01",
  "name": "Caneca artesanal",
  "description": "Caneca de cerâmica",
  "categoryId": "20b6192f-62f4-4f4f-8782-a82367df8836",
  "unitPrice": "49.90",
  "currency": "BRL",
  "active": true,
  "version": 1
}
```

### `AvailabilityResponse`

```json
{
  "date": "2026-12-10",
  "timezone": "America/Sao_Paulo",
  "slots": [
    {
      "startsAt": "2026-12-10T13:00:00Z",
      "endsAt": "2026-12-10T13:30:00Z",
      "capacity": 8,
      "availableCapacity": 2
    }
  ]
}
```

Slots fechados, passados, dentro da antecedência mínima, sobrepostos a bloqueios ou sem vagas não aparecem na lista.

### `OperatingConfigurationResponse`

```json
{
  "version": 5,
  "timezone": "America/Sao_Paulo",
  "cancellationCutoffMinutes": 60,
  "slotDurationMinutes": 30,
  "minimumLeadTimeMinutes": 120,
  "slotCapacity": 8,
  "weeklyHours": [
    {
      "weekday": 1,
      "opensAt": "09:00",
      "closesAt": "12:00"
    }
  ]
}
```

`weekday` segue ISO-8601 (`1` segunda a `7` domingo). Dia sem intervalo fica fechado. Uma alteração cria nova versão da configuração; `expectedVersion=0` inicia um tenant sem versão ativa. Duração, antecedência, capacidade e fuso são configurados pelo `ADMIN`, sem defaults globais.
Versões legadas ainda não configuradas podem retornar esses três parâmetros como `null`; até que um `ADMIN` publique valores completos, a consulta de disponibilidade retorna `409 AVAILABILITY_CONFIGURATION_INCOMPLETE`.

### `AvailabilityBlockResponse`

```json
{
  "id": "8eb4367f-7832-4911-9166-23788225c8d6",
  "type": "HOLIDAY",
  "startsAt": "2026-12-10T03:00:00Z",
  "endsAt": "2026-12-11T03:00:00Z",
  "reason": "Feriado municipal"
}
```

### `OrderResponse`

```json
{
  "id": "7d4a0f35-8275-4fde-89fb-c7b3b06b9e11",
  "orderNumber": "OF-2026-000184",
  "status": "PENDENTE",
  "scheduledStartAt": "2026-12-10T13:00:00Z",
  "scheduledEndAt": "2026-12-10T13:30:00Z",
  "currency": "BRL",
  "subtotal": "99.80",
  "total": "99.80",
  "items": [
    {
      "productId": "46103ed0-9f42-4f3d-b8ad-2fa454c9e6d4",
      "sku": "CANECA-01",
      "name": "Caneca artesanal",
      "quantity": 2,
      "unitPrice": "49.90",
      "lineTotal": "99.80"
    }
  ],
  "version": 0,
  "createdAt": "2026-12-03T15:30:00Z",
  "updatedAt": "2026-12-03T15:30:00Z"
}
```

### `OrderEventResponse`

```json
{
  "id": "25a3cf9f-3472-4c9a-9c89-40ee5f4697fe",
  "action": "STATUS_CHANGED",
  "fromStatus": "PENDENTE",
  "toStatus": "CONFIRMADO",
  "actor": {
    "userId": "7ca00dc5-703e-4be4-8fd0-41153976e6e9",
    "role": "ATENDENTE"
  },
  "reason": null,
  "occurredAt": "2026-12-03T15:35:00Z"
}
```

## 5. Catálogo de endpoints por recurso

Em todas as rotas protegidas, o tenant é derivado da identidade autenticada. Os exemplos de sucesso referenciam os DTOs desta seção; a coluna “erro principal” aponta para o envelope comum da seção 3.

### Auth

| Método e rota | Perfil | Request DTO / parâmetros | Response DTO e sucesso | Erro principal |
| --- | --- | --- | --- | --- |
| `GET /api/v1/auth/me` | Qualquer perfil autenticado | Sem body | `AuthContextResponse`, `200 OK` | `401 UNAUTHENTICATED` |

Não há `/login`, `/token` ou `/refresh` local no contrato: emissão/renovação de tokens é responsabilidade do IdP escolhido.

### Usuários

| Método e rota | Perfil | Request DTO / parâmetros | Response DTO e sucesso | Erro principal |
| --- | --- | --- | --- | --- |
| `GET /api/v1/users` | `ADMIN` | Query: `page`, `size`, `sort`, `role`, `status` | `PageResponse<UserMembershipResponse>`, `200 OK` | `403 FORBIDDEN` |
| `POST /api/v1/users` | `ADMIN` | `CreateUserRequest`; `Idempotency-Key` | `UserMembershipResponse`, `201 Created` | `409 USER_ALREADY_ASSOCIATED` |
| `GET /api/v1/users/{userId}` | `ADMIN` | `userId` UUID | `UserMembershipResponse`, `200 OK` | `404 RESOURCE_NOT_FOUND` |
| `PATCH /api/v1/users/{userId}` | `ADMIN` | `UpdateUserMembershipRequest` com `expectedVersion` | `UserMembershipResponse`, `200 OK` | `409 VERSION_CONFLICT` |

`POST /users` associa uma identidade já verificada pelo IdP ao tenant; não cria senha local. `PATCH` altera apenas papel/estado permitidos; não altera identidade do IdP.

### Produtos e categorias

Categorias aparecem como opção no modelo de dados, mas ainda não são requisito confirmado em `SPEC.md`. As rotas de `/categories` são `[Condicional]` e não devem ser publicadas até a validação do escopo.

| Método e rota | Perfil | Request DTO / parâmetros | Response DTO e sucesso | Erro principal |
| --- | --- | --- | --- | --- |
| `GET /api/v1/products` | Qualquer perfil autenticado | Query: `page`, `size`, `sort`, `categoryId`, `active` | `PageResponse<ProductResponse>`, `200 OK` | `400 VALIDATION_ERROR` |
| `POST /api/v1/products` | `ADMIN` | `CreateProductRequest`; `Idempotency-Key` | `ProductResponse`, `201 Created` | `409 SKU_ALREADY_EXISTS` |
| `GET /api/v1/products/{productId}` | Qualquer perfil autenticado | `productId` UUID | `ProductResponse`, `200 OK` | `404 RESOURCE_NOT_FOUND` |
| `PATCH /api/v1/products/{productId}` | `ADMIN` | `UpdateProductRequest` com `expectedVersion` | `ProductResponse`, `200 OK` | `409 VERSION_CONFLICT` |
| `GET /api/v1/categories` `[Condicional]` | Qualquer perfil autenticado | Query: `page`, `size`, `sort`, `active` | `PageResponse<CategoryResponse>`, `200 OK` | `400 VALIDATION_ERROR` |
| `POST /api/v1/categories` `[Condicional]` | `ADMIN` | `CreateCategoryRequest`; `Idempotency-Key` | `CategoryResponse`, `201 Created` | `409 CATEGORY_SLUG_ALREADY_EXISTS` |
| `PATCH /api/v1/categories/{categoryId}` `[Condicional]` | `ADMIN` | `UpdateCategoryRequest` com `expectedVersion` | `CategoryResponse`, `200 OK` | `409 VERSION_CONFLICT` |

Desativar produto/categoria é atualização de `active=false`; não há exclusão física de recurso referenciado por pedido.

### Disponibilidade e horários

| Método e rota | Perfil | Request DTO / parâmetros | Response DTO e sucesso | Erro principal |
| --- | --- | --- | --- | --- |
| `GET /api/v1/availability?date=YYYY-MM-DD` | Qualquer perfil autenticado | Data de calendário no fuso configurado do tenant | `AvailabilityResponse`, `200 OK` | `400 VALIDATION_ERROR`; `409 AVAILABILITY_CONFIGURATION_INCOMPLETE` |
| `GET /api/v1/admin/operating-configuration` | `ADMIN` | Sem body | `OperatingConfigurationResponse`, `200 OK` | `403 FORBIDDEN`; `404 OPERATING_CONFIGURATION_NOT_FOUND` |
| `PUT /api/v1/admin/operating-configuration` | `ADMIN` | `UpdateOperatingConfigurationRequest` com `expectedVersion` | `OperatingConfigurationResponse`, `200 OK` | `409 OPERATING_CONFIGURATION_VERSION_CONFLICT` |
| `POST /api/v1/admin/availability/blocks` | `ADMIN` | `CreateAvailabilityBlockRequest` | `AvailabilityBlockResponse`, `201 Created` | `403 FORBIDDEN`; `400 VALIDATION_ERROR` |

`GET /availability` calcula as faixas a partir dos horários semanais no fuso IANA do tenant. A consulta é informativa; a criação do pedido precisa reservar a capacidade atomicamente. `PUT` exige a versão observada e cria uma configuração completa nova, preservando a versão anterior. A ausência de horários semanais significa dia fechado. O bloqueio usa `date` e, opcionalmente, `startTime`/`endTime` locais; omitindo ambos, bloqueia o dia inteiro. Slots que cruzam qualquer parte do intervalo são omitidos, e pedidos já existentes não são cancelados.

### Pedidos

| Método e rota | Perfil | Request DTO / parâmetros | Response DTO e sucesso | Erro principal |
| --- | --- | --- | --- | --- |
| `POST /api/v1/orders` | `CLIENTE`; criação delegada não habilitada | `CreateOrderRequest` | `OrderResponse`, `201 Created` e `Location` | `400 VALIDATION_ERROR`; `409 SLOT_UNAVAILABLE` |
| `GET /api/v1/orders` | Qualquer perfil autenticado | Query: `page`, `size`, `status`, `from`, `to` | `PageResponse<OrderResponse>`, `200 OK` | `400 VALIDATION_ERROR` |
| `GET /api/v1/orders/{orderId}` | Dono, `ATENDENTE` ou `ADMIN` do tenant | `orderId` UUID | `OrderResponse`, `200 OK` | Implementado: `404 RESOURCE_NOT_FOUND` para inexistente/fora do escopo |
| `PATCH /api/v1/orders/{orderId}` | Dono elegível; `ATENDENTE`/`ADMIN` para correção autorizada | `UpdateOrderRequest` com `expectedVersion` | `OrderResponse`, `200 OK` | `409 SLOT_UNAVAILABLE` ou `ORDER_VERSION_CONFLICT` |
| `POST /api/v1/orders/{orderId}/transitions` | Papel depende de `targetStatus` e estado atual | `TransitionOrderRequest` com `expectedVersion` | `OrderResponse`, `200 OK` | `409 ORDER_INVALID_TRANSITION` |
| `GET /api/v1/orders/{orderId}/events` | Dono, `ATENDENTE` ou `ADMIN` do tenant | Query: `page`, `size`, `sort` | `PageResponse<OrderEventResponse>`, `200 OK` | `404 RESOURCE_NOT_FOUND` |

`PATCH /orders/{id}` atualiza somente campos editáveis pela política. Se `items` estiver presente, substitui a coleção completa; `availabilitySlotId` e itens são revalidados juntos. `targetStatus` aceita somente estados da máquina do `SPEC.md`; `CANCELADO` requer autorização, prazo/estado elegível e motivo quando aplicável.

Na listagem implementada, `from` e `to` são instantes ISO-8601 UTC que filtram o início agendado (`scheduledStartAt`) no intervalo semiaberto `[from, to)`. Ambos devem ser informados juntos; `from` precisa ser anterior a `to`. A ordenação é fixa e estável por `createdAt` decrescente e UUID decrescente; `size` é limitado a 100. A transição usa `expectedVersion`; `Idempotency-Key` ainda não é suportado neste comando.

### Pagamentos e custódia

**Nenhum endpoint de pagamento, `escrow`, estorno ou webhook faz parte da v1.** O MVP não exige pagamento para confirmar pedido e não recebe/retem fundos. A conclusão grava uma intenção `RELEASE_REQUESTED`; o cancelamento grava `REFUND_REQUESTED`, ambas pendentes e idempotentes por pedido/ação, sem afirmar liberação ou estorno real. A inclusão futura exige novo contrato aprovado, provedor definido, regras de liquidação/reembolso/disputa e controles legais.

### Configurações administrativas

As operações administrativas disponíveis são `GET/PUT /admin/operating-configuration` e `POST /admin/availability/blocks`. Todas exigem `ADMIN` autenticado no tenant. Versões de configuração e bloqueios guardam o ator e os dados da alteração; não há API cross-tenant nem edição de segredos de integração.

## 6. Contratos de Request DTO e exemplos

### Usuários

`CreateUserRequest` associa somente uma identidade validada pelo IdP. Campos não permitidos incluem `companyId`, `status` inicial arbitrário, senha ou permissões livres.

```json
{
  "identityProvider": "idp-principal",
  "identitySubject": "sub-opaque-8451",
  "email": "ana@example.test",
  "displayName": "Ana Souza",
  "role": "CLIENTE"
}
```

`UpdateUserMembershipRequest`:

```json
{
  "role": "ATENDENTE",
  "status": "ACTIVE",
  "expectedVersion": 1
}
```

Erros principais: `USER_ALREADY_ASSOCIATED` (`409`) para associação existente; `FORBIDDEN` (`403`) para perfil sem gestão; `VERSION_CONFLICT` (`409`) para atualização baseada em versão antiga.

### Produtos e categorias

`CreateProductRequest`:

```json
{
  "sku": "CANECA-01",
  "name": "Caneca artesanal",
  "description": "Caneca de cerâmica",
  "categoryId": "20b6192f-62f4-4f4f-8782-a82367df8836",
  "unitPrice": "49.90",
  "currency": "BRL"
}
```

O preço é definido por `ADMIN`; cliente não o envia na criação de pedido. `UpdateProductRequest` aceita somente campos editáveis e `expectedVersion`; nunca altera snapshot de pedidos existentes.

```json
{
  "name": "Caneca artesanal azul",
  "unitPrice": "52.90",
  "active": true,
  "expectedVersion": 1
}
```

`CreateCategoryRequest` (somente se categorias forem aprovadas):

```json
{
  "slug": "ceramica",
  "name": "Cerâmica",
  "description": "Peças artesanais"
}
```

Sucesso: `ProductResponse`/`CategoryResponse` da seção 4. Erro principal: SKU/slug duplicado no tenant retorna `409`; produto/categoria fora do tenant retorna `404`.

### Configuração e disponibilidade

`UpdateOperatingConfigurationRequest`:

```json
{
  "expectedVersion": 4,
  "timezone": "America/Sao_Paulo",
  "cancellationCutoffMinutes": 60,
  "slotDurationMinutes": 30,
  "minimumLeadTimeMinutes": 120,
  "slotCapacity": 8,
  "weeklyHours": [
    {
      "weekday": 1,
      "opensAt": "09:00",
      "closesAt": "12:00"
    },
    {
      "weekday": 1,
      "opensAt": "13:00",
      "closesAt": "17:00"
    }
  ]
}
```

`CreateAvailabilityBlockRequest`:

```json
{
  "date": "2026-12-10",
  "type": "BLOCK",
  "startTime": "12:00",
  "endTime": "13:00",
  "reason": "Manutenção do local"
}
```

`type` aceita `BLOCK` ou `HOLIDAY`. `startTime` e `endTime` devem ser informados juntos; omitidos, bloqueiam a data inteira no fuso configurado. A configuração semanal valida intervalos não sobrepostos e cria uma versão auditável vinculada ao ator. Nenhuma alteração administrativa cancela reservas existentes.

### Pedidos

`CreateOrderRequest` (contrato implementado):

```json
{
  "scheduledStartAt": "2026-12-10T13:00:00Z",
  "items": [
    {
      "productId": "46103ed0-9f42-4f3d-b8ad-2fa454c9e6d4",
      "quantity": 2
    }
  ]
}
```

Somente `CLIENTE` pode criar nesta implementação; criação delegada continua `[Planejado]`. O comprador/tenant vêm do principal. `scheduledStartAt` precisa corresponder a uma faixa no funcionamento configurado, respeitar a antecedência e não estar bloqueado. `unitPrice`, subtotal, total, status, moeda, tenant e ator não são aceitos como fonte de verdade. O campo `Idempotency-Key` ainda não é suportado.

Resposta de sucesso:

```json
{
  "id": "7d4a0f35-8275-4fde-89fb-c7b3b06b9e11",
  "orderNumber": "OF-2026-000184",
  "status": "PENDENTE",
  "scheduledStartAt": "2026-12-10T13:00:00Z",
  "scheduledEndAt": "2026-12-10T13:30:00Z",
  "currency": "BRL",
  "subtotal": "99.80",
  "total": "99.80",
  "items": [
    {
      "productId": "46103ed0-9f42-4f3d-b8ad-2fa454c9e6d4",
      "sku": "CANECA-01",
      "name": "Caneca artesanal",
      "quantity": 2,
      "unitPrice": "49.90",
      "lineTotal": "99.80"
    }
  ],
  "version": 0,
  "createdAt": "2026-12-03T15:30:00Z",
  "updatedAt": "2026-12-03T15:30:00Z"
}
```

`UpdateOrderRequest` atualiza somente campos presentes; lista `items`, quando presente, substitui a lista completa:

```json
{
  "availabilitySlotId": "8eb4367f-7832-4911-9166-23788225c8d6",
  "items": [
    {
      "productId": "46103ed0-9f42-4f3d-b8ad-2fa454c9e6d4",
      "quantity": 1
    }
  ],
  "notes": "Atualização solicitada pelo cliente",
  "expectedVersion": 0
}
```

`TransitionOrderRequest`:

```json
{
  "targetStatus": "CONFIRMADO",
  "reason": null,
  "expectedVersion": 1
}
```

Para cancelar, usar `targetStatus: "CANCELADO"` e incluir `reason` conforme a política. O servidor aplica perfil, estado, prazo, disponibilidade e versão; não aceita mudança direta de estado via `PATCH /orders/{id}`.

Sucesso retorna `OrderResponse`. O evento é gravado em `order_history`; endpoint para consultar eventos ainda não está implementado. Erros principais: `ORDER_INVALID_TRANSITION`, `ORDER_CANCELLATION_WINDOW_CLOSED` e `ORDER_VERSION_CONFLICT`, todos `409`; motivo ausente retorna `400 VALIDATION_ERROR`.

## 7. Respostas por endpoint e códigos principais

Os corpos de sucesso de cada endpoint usam o DTO indicado no catálogo. Para evitar variações no contrato de erro, todas as rotas usam `ApiErrorResponse` da seção 3; o código primário de cada rota está na coluna “Erro principal”. Rotas `GET` recebem query/path parameters, não body; `204` não é usado nesta proposta para permitir que mutações retornem o estado atualizado.

| Endpoint | Exemplo de sucesso | Erro principal (HTTP e `code`) |
| --- | --- | --- |
| `GET /auth/me` | `AuthContextResponse` | `401 UNAUTHENTICATED` |
| `GET /users` | Página de `UserMembershipResponse` | `403 FORBIDDEN` |
| `POST /users` | Body `CreateUserRequest` → `UserMembershipResponse` | `409 USER_ALREADY_ASSOCIATED` |
| `GET /users/{userId}` | `UserMembershipResponse` | `404 RESOURCE_NOT_FOUND` |
| `PATCH /users/{userId}` | Body `UpdateUserMembershipRequest` → `UserMembershipResponse` | `409 VERSION_CONFLICT` |
| `GET /products` | Página de `ProductResponse` | `400 VALIDATION_ERROR` |
| `POST /products` | Body `CreateProductRequest` → `ProductResponse` | `409 SKU_ALREADY_EXISTS` |
| `GET /products/{productId}` | `ProductResponse` | `404 RESOURCE_NOT_FOUND` |
| `PATCH /products/{productId}` | Body `UpdateProductRequest` → `ProductResponse` | `409 VERSION_CONFLICT` |
| `GET /categories` `[Condicional]` | Página de `CategoryResponse` | `400 VALIDATION_ERROR` |
| `POST /categories` `[Condicional]` | Body `CreateCategoryRequest` → `CategoryResponse` | `409 CATEGORY_SLUG_ALREADY_EXISTS` |
| `PATCH /categories/{categoryId}` `[Condicional]` | Body `UpdateCategoryRequest` → `CategoryResponse` | `409 VERSION_CONFLICT` |
| `GET /availability?date=YYYY-MM-DD` | `AvailabilityResponse` | `400 VALIDATION_ERROR`; `409 AVAILABILITY_CONFIGURATION_INCOMPLETE` |
| `GET /admin/operating-configuration` | `OperatingConfigurationResponse` | `403 FORBIDDEN` |
| `PUT /admin/operating-configuration` | Body `UpdateOperatingConfigurationRequest` → `OperatingConfigurationResponse` | `409 OPERATING_CONFIGURATION_VERSION_CONFLICT` |
| `POST /admin/availability/blocks` | Body `CreateAvailabilityBlockRequest` → `AvailabilityBlockResponse` | `403 FORBIDDEN` |
| `POST /orders` | Body `CreateOrderRequest` → `OrderResponse` e `Location` | `409 SLOT_UNAVAILABLE` |
| `GET /orders` | Página de `OrderResponse` | `400 VALIDATION_ERROR` |
| `GET /orders/{orderId}` | `OrderResponse` | `404 RESOURCE_NOT_FOUND` |
| `PATCH /orders/{orderId}` | Body `UpdateOrderRequest` → `OrderResponse` | `409 SLOT_UNAVAILABLE` |
| `POST /orders/{orderId}/transitions` | Body `TransitionOrderRequest` → `OrderResponse` | `409 ORDER_INVALID_TRANSITION` |
| `GET /orders/{orderId}/events` | Página de `OrderEventResponse` | `404 RESOURCE_NOT_FOUND` |

Falhas `400`, `401`, `403`, `404`, `409` e `500` sempre usam o mesmo envelope JSON. Erros de indisponibilidade/concorrência não criam pedido parcial; erros inesperados não incluem detalhes internos.

## 8. Por que fizemos assim

DTOs separados de entidades do banco impedem *Mass Assignment*: o cliente não pode escolher tenant, papel, ator, estado ou total apenas incluindo campos no JSON. Cada operação aceita somente os dados que aquele perfil pode alterar; preço e capacidade são revalidados no servidor.

Responses enxutas aplicam *Trim* de resposta: expõem somente os campos necessários ao consumidor, sem IDs internos desnecessários, dados de outros tenants, segredos, relacionamentos JPA ou detalhes operacionais. Isso reduz vazamento de dados e mantém o contrato estável mesmo que o modelo persistente evolua.
