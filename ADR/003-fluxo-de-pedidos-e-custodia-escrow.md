# ADR-003 — Fluxo de pedidos e custódia (*escrow*)

## Status

Proposto

## Contexto

Há uma proposta inicial de ciclo de pedido em `docs/01-escopo-mvp.md`, mas o repositório não possui entidades, migrations, API ou integração financeira. Custódia real envolve efeitos externos, idempotência, reconciliação e decisões jurídicas/operacionais ainda desconhecidas.

## Opções Consideradas

1. **Um único estado para pedido e pagamento:** simples, mas mistura execução comercial e resultado financeiro e torna cancelamento/reconciliação ambíguos.
2. **Máquinas de estado separadas com eventos auditáveis:** maior clareza e permite integrar provedor sem reescrever o pedido.
3. **Manter fundos diretamente na plataforma sem provedor definido:** não é aceitável sem desenho financeiro, controles e aprovação regulatória.

## Decisão

Modelar `[Planejado]` pedido e custódia como ciclos de vida separados, vinculados por referência e invariantes. Registrar transição e evento local na mesma transação; chamadas externas não ocorrem dentro da transação PostgreSQL. Operações financeiras usam idempotência, confirmação autenticada do provedor e reconciliação. Até definir provedor, merchant of record, titularidade e obrigações legais, o produto não deve receber ou reter fundos; nomes de estado de escrow não representam saldo custodiado.

Regras iniciais propostas: liberar apenas após critério de conclusão; cancelamento antes da captura encerra intenção; após captura requer estorno; após liberação exige operação compensatória, nunca reescrita do histórico; disputa/resultado ambíguo bloqueia ação automática.

## Consequências

- Mantém consistência e auditoria separadas para pedido e dinheiro.
- Exige desenho de webhooks, idempotência, falhas ambíguas, conciliação e eventual outbox.
- Status, cardinalidade de pagamento por pedido, prazos, disputa, taxas, estorno parcial e dupla aprovação dependem de produto/provedor/jurídico.
- Nenhum fluxo financeiro é implementado neste repositório; revisar o ADR antes de assumir custódia real.
