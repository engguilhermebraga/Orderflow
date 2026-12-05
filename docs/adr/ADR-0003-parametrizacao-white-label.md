# ADR-0003 — Parametrização *white-label* por tenant

## Status

Proposto — estratégia de produto e persistência ainda não implementada.

## Data

2026-12-03

## Contexto

O Orderflow pretende atender organizações com marcas e formas de operação distintas, incluindo retirada, entrega, serviço e produção, sem manter forks de código. A [ARCHITECTURE.md](../../ARCHITECTURE.md) separa configuração global de infraestrutura de política/branding por tenant e determina que identidade visual não concede autorização. O [DATA_MODEL.md](../../DATA_MODEL.md) propõe uma configuração do tenant versionada, mas não fecha a representação relacional versus JSONB.

Não há tenants, configuração persistida, autenticação ou isolamento multi-tenant implementados. A origem confiável do tenant, os modelos de operação suportados e quais parâmetros podem variar ainda precisam de aprovação.

## Opções Consideradas

1. **Forks ou condicionais por cliente no código:** permite customização imediata, mas multiplica manutenção e pode criar comportamento divergente ou controles inconsistentes.
2. **Configuração validada por tenant sobre um núcleo comum:** permite variar somente capacidades e políticas explicitamente suportadas; exige validação, versionamento e isolamento.
3. **Plugins ou scripts arbitrários fornecidos por tenant:** máxima flexibilidade, mas aumenta a superfície de ataque e dificulta teste, suporte e atualização segura.
4. **Configuração global em variáveis de ambiente:** apropriada para diferenças entre ambientes e segredos de deploy, mas não para armazenar as preferências de muitos tenants no mesmo runtime.

## Decisão

Adotar uma base de código e um conjunto compartilhado de casos de uso, com configuração validada e versionada por tenant. A configuração seleciona modos e capacidades suportados — por exemplo, `PICKUP`, `DELIVERY`, `SERVICE` ou `PRODUCTION` — e seus parâmetros aplicáveis, como horário, fuso, capacidade, antecedência, campos de coleta/entrega e etapas operacionais. Esses modos são exemplos solicitados e ainda não são enumerações aprovadas no `SPEC.md`; fechar o escopo antes de implementá-los.

Os modos são opções finitas implementadas e testadas pelo produto; não representam scripts ou regras executáveis fornecidas por clientes. Regras com invariantes diferentes devem ser encapsuladas em políticas/estratégias de domínio substituíveis sob contratos comuns, e a combinação de modo e parâmetros deve ser validada antes de ativação.

Separar as fontes de configuração:

- **Infraestrutura e segredos globais:** variáveis de ambiente ou secret manager por ambiente; credenciais nunca ficam em repositório, DTO ou texto claro na configuração do tenant.
- **Negócio e operação:** parâmetros versionados e isolados por tenant; alterações autorizadas, validadas e auditadas.
- **Marca e apresentação:** nome, logotipo, cores e textos; nunca usados para autenticação, autorização ou resolução insegura do tenant.
- **Integrações:** tenant armazena somente seleção/capacidade permitida e referência opaca ao segredo; o adapter recebe o segredo do gerenciador apropriado.

Resolver o tenant de contexto autenticado ou domínio validado pelo servidor. Não confiar em `tenantId` arbitrário enviado no body/header. Registrar no pedido a versão e os valores relevantes da política aplicada para que mudanças futuras não alterem pedidos existentes. A escolha entre colunas relacionais, tabelas específicas e JSONB versionado permanece aberta até aprovação do schema e dos parâmetros suportados.

## Consequências Positivas

- Atende vários clientes sem duplicar código nem manter branches/forks por operação.
- Mudanças de branding e política ficam escopadas e auditáveis, sem conferir privilégios.
- Permite evoluir modos operacionais em etapas, preservando regras comuns de identidade, pedido, concorrência e histórico.
- Segredos globais ficam fora do versionamento e separados dos dados funcionais por tenant.

## Consequências Negativas

- A configuração exige esquema, validação, versionamento, migração de versões e comportamento explícito para valores inválidos; não se deve aplicar default permissivo.
- Combinações de modos e parâmetros aumentam a matriz de testes e precisam de limites para evitar configurações contraditórias.
- Parte da representação persistente, dos modos do MVP e do contexto confiável do tenant continua pendente; não assumir JSONB nem publicar novos modos sem ADR/contrato revisado.
- Uma personalização que não caiba nas capacidades suportadas exigirá decisão de produto e evolução explícita do domínio, não código específico de cliente.
