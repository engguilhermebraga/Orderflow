# ADR-001 — Arquitetura em camadas e contratos explícitos

## Status

Proposto

## Contexto

O repositório tem somente o bootstrap Spring Boot; não existem ainda camadas de negócio, endpoints ou persistência aplicada. `AGENTS.md` e os documentos iniciais recomendam domínio independente, Controllers/DTOs, casos de uso, ports e adapters. A plataforma deverá evoluir pedidos e integrações financeiras sem acoplar o núcleo a framework ou fornecedor.

## Opções Consideradas

1. **Monólito em camadas com Ports & Adapters:** um deploy inicialmente simples, com limites internos explícitos.
2. **Monólito sem limites internos:** menos estrutura no início, mas maior acoplamento entre HTTP, JPA e regras.
3. **Microsserviços desde o início:** isolamento de deploy, com custo operacional e consistência distribuída antes de haver necessidades demonstradas.

## Decisão

Adotar como direção `[Planejado]` um monólito modular em camadas e Ports & Adapters. Controllers adaptam HTTP por DTOs; casos de uso coordenam; domínio aplica regras e máquina de estados; ports isolam persistência e serviços externos. Não expor entidades JPA como contrato público. Iniciar com separação por módulos/pacotes, sem assumir microsserviços.

## Consequências

- Facilita testar regras sem infraestrutura e trocar adapters.
- Transições e evento correspondente devem ser atômicos na persistência.
- Requer disciplina para evitar Controllers com regra de negócio e abstrações desnecessárias.
- Esta decisão ainda não corresponde a código/camadas existentes; validar nomes de módulos e limites ao implementar a primeira fatia.
