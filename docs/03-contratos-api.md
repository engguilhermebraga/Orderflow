# Contratos iniciais da API

Os contratos abaixo são uma proposta para a primeira versão REST. JSON usa `camelCase`, datas em ISO 8601 UTC e valores monetários como decimal serializado, com moeda explícita. Os DTOs HTTP não são entidades JPA nem objetos de domínio.

## Contexto da organização

Todas as operações de pedido são escopadas por organização. O mecanismo de autenticação e a forma de obter esse contexto ainda não foram escolhidos. Um `tenantId` enviado pelo chamador pode servir a uma demonstração local, mas não autentica nem autoriza acesso e não deve ser tratado como seguro em produção.

## Endpoints

| Método e caminho | Finalidade | Sucesso |
| --- | --- | --- |
| `GET /api/v1/health` | Verificar aplicação e conexão com o banco, sem revelar detalhes internos. | `200 OK`; `503 Service Unavailable` se a dependência necessária estiver indisponível. |
| `POST /api/v1/orders` | Criar pedido e itens; calcular totais no servidor; registrar evento inicial. | `201 Created` e `Location`; `200 OK` para repetição idempotente equivalente. |
| `GET /api/v1/orders/{orderId}` | Consultar pedido, itens e estado atual no contexto da organização. | `200 OK`. |
| `GET /api/v1/orders` | Listar com paginação e filtros permitidos, como estado e período. | `200 OK`. |
| `GET /api/v1/orders/{orderId}/events` | Consultar histórico cronológico do pedido. | `200 OK`. |
| `POST /api/v1/orders/{orderId}/transitions` | Solicitar transição de estado e registrar motivo/evento. | `200 OK`; conflito concorrente ou transição inválida em `409 Conflict`. |

As operações mutáveis exigem `Idempotency-Key`. O escopo e a retenção dessas chaves serão definidos antes da implementação.

## DTOs propostos

### Criar pedido — entrada

```json
{
  "requesterRef": "referencia-opaca",
  "currency": "BRL",
  "items": [
    {
      "catalogItemId": "uuid",
      "quantity": 2
    }
  ],
  "notes": "Instruções opcionais"
}
```

O preço unitário, descrição e totais não são confiados ao cliente: são consultados/validados no catálogo e copiados como snapshot. Se o produto decidir aceitar itens sem catálogo, essa regra deve ser revista antes de publicar o contrato.

### Pedido — saída

```json
{
  "id": "uuid",
  "code": "código-publico",
  "status": "PENDENTE",
  "currency": "BRL",
  "subtotal": "20.00",
  "total": "20.00",
  "items": [
    {
      "catalogItemId": "uuid",
      "code": "item-001",
      "description": "Descrição no momento da criação",
      "quantity": 2,
      "unitPrice": "10.00",
      "subtotal": "20.00"
    }
  ],
  "createdAt": "2026-01-01T12:00:00Z",
  "updatedAt": "2026-01-01T12:00:00Z"
}
```

### Transição — entrada

```json
{
  "targetStatus": "CONFIRMADO",
  "reason": "Observação opcional",
  "expectedVersion": 3
}
```

O ator/origem deve ser derivado de contexto confiável quando houver autenticação; não aceitar identidade arbitrária do corpo como prova de autorização. A obrigatoriedade de `reason` depende do estado e da política acordada.

### Evento — saída

```json
{
  "id": "uuid",
  "fromStatus": "PENDENTE",
  "toStatus": "CONFIRMADO",
  "reason": "Validado pelo operador",
  "actorRef": "referencia-opaca",
  "occurredAt": "2026-01-01T12:05:00Z"
}
```

## Paginação

Listagens aceitam `page` (base zero), `size` com limite máximo configurado e filtros documentados. A resposta inclui `items`, `page`, `size`, `totalElements` e `totalPages`. A ordenação padrão é data de criação decrescente com desempate por identificador.

## Erros

Formato uniforme:

```json
{
  "timestamp": "2026-01-01T12:00:00Z",
  "status": 409,
  "code": "ORDER_INVALID_TRANSITION",
  "message": "A transição solicitada não é permitida.",
  "path": "/api/v1/orders/uuid/transitions",
  "fieldErrors": [],
  "traceId": "identificador-de-correlacao"
}
```

| HTTP | Uso |
| --- | --- |
| `400 Bad Request` | JSON malformado, parâmetro inválido ou validação de campo. |
| `404 Not Found` | Pedido inexistente ou fora do escopo visível ao chamador. |
| `409 Conflict` | Transição inválida, versão concorrente divergente ou chave idempotente reutilizada com payload diferente. |
| `503 Service Unavailable` | Banco/dependência necessária indisponível no endpoint de saúde. |
| `500 Internal Server Error` | Falha inesperada, com mensagem sanitizada e identificador de correlação. |

Não devolver stack traces, SQL, segredos ou detalhes de infraestrutura. A distinção entre `400` e `409` para cada caso deve permanecer consistente e ser coberta por testes.
