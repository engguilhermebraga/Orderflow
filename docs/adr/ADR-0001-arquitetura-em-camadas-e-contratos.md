# ADR-0001 — Arquitetura em camadas e contratos explícitos

## Status

Proposto — direção arquitetural ainda não implementada.

## Data

2026-12-03

## Contexto

O repositório contém apenas o bootstrap Spring Boot e não possui Controllers, DTOs, Services, domínio, Repositories, adapters ou migrations de negócio. A visão de [ARCHITECTURE.md](../../ARCHITECTURE.md) define como alvo um monólito modular em camadas com Ports & Adapters; o [DATA_MODEL.md](../../DATA_MODEL.md) descreve apenas um modelo persistente proposto.

O fluxo de pedidos precisa manter regras de negócio, estados e auditoria independentes do transporte HTTP, do Spring, do JPA e de provedores externos. A API também precisa aceitar somente os campos autorizados por operação e não pode expor estruturas persistentes como contrato público.

## Opções Consideradas

1. **Camadas com domínio isolado e contratos explícitos:** Controllers e DTOs na borda; casos de uso na aplicação; políticas e estados no domínio; ports para persistência e integrações.
2. **Controllers ligados diretamente ao JPA:** menor estrutura inicial, mas mistura validação HTTP, regras e persistência, dificultando testes e mudanças.
3. **Entidades JPA como contratos da API:** reduz mapeamento inicial, mas expõe detalhes internos, acopla a API ao schema e aumenta o risco de *Mass Assignment*.
4. **Microsserviços desde o início:** separação de deploy, mas adiciona custo operacional e consistência distribuída sem necessidade demonstrada.

## Decisão

Adotar como direção `[Planejado]` um monólito modular com responsabilidades separadas:

- **Controller:** borda HTTP, autenticação/autorização e validação de protocolo; não contém regra de negócio nem acessa JPA diretamente.
- **DTO:** contrato de entrada e saída específico por operação, sem campos de entidade que não sejam necessários.
- **Application/Service:** orquestra casos de uso, transações e ports.
- **Domain:** regras puras, invariantes e máquina de estados, sem dependência de framework.
- **Repository/Infrastructure:** adapters de persistência e integrações externas atrás de interfaces definidas pelo núcleo.

DTOs são obrigatórios na borda HTTP. Entidades JPA não são serializadas nem aceitas diretamente em requests. Mudanças de contrato são deliberadas e independentes das mudanças internas do schema.

## Consequências Positivas

- Regras de domínio podem ser verificadas sem inicializar infraestrutura web ou banco.
- A validação de autorização e os campos editáveis ficam explícitos por operação, reduzindo risco de *Mass Assignment* e exposição acidental.
- A persistência e integrações podem evoluir por adapters sem transferir suas dependências ao domínio.
- Mantém um único deploy inicial, sem impor o custo de microsserviços.

## Consequências Negativas

- Exige mapeamento entre DTOs, modelos de aplicação/domínio e persistência; esse custo deve ser mantido proporcional ao caso de uso.
- Requer disciplina para impedir lógica em Controllers, dependência do domínio em JPA ou abstrações sem necessidade.
- A arquitetura ainda é uma decisão planejada: pacotes, módulos e fronteiras finais devem ser validados na primeira fatia vertical, sem alterar o princípio de isolamento sem revisão deste ADR.
