# ADR-002 — White-label por configuração de tenant

## Status

Proposto

## Contexto

O objetivo do Orderflow é atender organizações com marca e políticas variáveis sem forks de código. Não existem ainda tenants, usuários, configuração ou isolamento persistidos. A estratégia de identidade e a fonte confiável do tenant ainda não foram escolhidas.

## Opções Consideradas

1. **Forks/variantes de código por cliente:** customização direta, mas cria divergência, patching duplicado e risco de segurança.
2. **Configuração versionada por tenant:** núcleo comum, com opções permitidas e validação; exige desenho de schema e governança.
3. **Código de plugin/scripts arbitrários por tenant:** flexível, mas amplia superfície de ataque e complexidade operacional.

## Decisão

Preferir `[Planejado]` uma única base de código com configuração de tenant validada e versionada para identidade visual e opções de política explicitamente suportadas. Não permitir scripts arbitrários nem usar branding como autorização. Resolver tenant por identidade/domínio confiável; um `tenantId` enviado pelo cliente não é fronteira de segurança. Snapshot/versionar configuração usada por cada pedido quando afetar seu comportamento.

## Consequências

- Permite operação multi-cliente sem forks e mantém regras centrais testáveis.
- Mudanças de política precisam de versão, auditoria e regras claras de aplicação prospectiva/retroativa.
- Exige isolamento em consultas, comandos, chaves e cache; RLS pode ser defesa adicional, ainda não implementada.
- Permanecem pendentes: modelo de identidade, representação relacional/JSONB, customização permitida e acesso de suporte.
