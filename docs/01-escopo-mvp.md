# Escopo do MVP

## Objetivo

Estabelecer uma base white-label, modular e demonstrável para gerenciar o ciclo de vida de pedidos. O fluxo padrão deve funcionar sem integrações externas e permitir adaptação a diferentes organizações por configuração de marca e política, sem alterar o núcleo do domínio.

A arquitetura segue separação em camadas e Ports & Adapters: regras e máquina de estados ficam no domínio; casos de uso coordenam operações; HTTP, persistência e integrações são adapters substituíveis.

## Atores e limites

| Ator | Responsabilidades previstas |
| --- | --- |
| Cliente/solicitante | Criar pedidos, consultar andamento e solicitar cancelamento quando permitido. |
| Operador/atendente | Acompanhar a fila, validar pedidos e avançar ou recusar etapas operacionais. |
| Gestor/administrador | Definir marca e política básica, manter itens de catálogo e tratar exceções. |
| Sistema/integrações | Poderá integrar pagamentos, estoque, notificações e faturamento em fases futuras. |

O MVP documenta esses perfis de negócio, mas autenticação, autorização por perfil e identidade do solicitante ainda precisam de decisão e não devem ser simuladas como segurança de produção.

## Entidades centrais

- **Organização (tenant):** identifica o contexto white-label e é a raiz de isolamento dos dados.
- **Configuração e política de fluxo:** identidade visual e opções da organização; regras de transição configuráveis devem ter formato/versionamento definidos antes de serem editáveis em produção.
- **Item de catálogo:** código, descrição, preço vigente e disponibilidade, sob uma organização.
- **Pedido:** código, organização, referência do solicitante, estado, moeda, totais, observações e datas.
- **Item do pedido:** referência/código e descrição do item no momento da compra, quantidade, preço unitário e subtotal como snapshot imutável.
- **Evento do pedido:** estado anterior e novo, motivo, ator/origem e instante da mudança; trilha append-only.

Os totais são calculados no servidor a partir dos itens validados. O contrato de criação não deve aceitar total calculado pelo cliente como fonte de verdade.

## Estados e transições

Estados previstos: `RASCUNHO` (opcional), `PENDENTE`, `CONFIRMADO`, `EM_ANDAMENTO`, `CONCLUIDO`, `CANCELADO` e `RECUSADO`.

Matriz padrão:

| Estado atual | Próximos estados permitidos |
| --- | --- |
| `RASCUNHO` | `PENDENTE`, `CANCELADO` |
| `PENDENTE` | `CONFIRMADO`, `RECUSADO`, `CANCELADO` |
| `CONFIRMADO` | `EM_ANDAMENTO`, `CANCELADO` conforme política |
| `EM_ANDAMENTO` | `CONCLUIDO`, `CANCELADO` conforme política de exceção/estorno |
| `CONCLUIDO` | Nenhum |
| `CANCELADO` | Nenhum |
| `RECUSADO` | Nenhum |

Para reduzir estados sem uso no primeiro fluxo demonstrável, a proposta inicial é criar diretamente em `PENDENTE` e deixar `RASCUNHO` desativado. `CONCLUIDO`, `CANCELADO` e `RECUSADO` são finais. Qualquer transição fora da matriz deve ser rejeitada explicitamente pelo domínio/serviço, sem atualização parcial.

Ainda precisam de confirmação de produto: janela de cancelamento após confirmação, condições e efeitos de cancelamento em andamento, motivos obrigatórios para recusa/cancelamento e quais transições cada perfil pode solicitar.

## Dentro do MVP

- Criar pedidos com itens e totais calculados no servidor.
- Consultar pedidos e sua trilha de eventos.
- Aplicar a máquina de estados padrão e persistir cada evento.
- Manter configuração básica por organização e catálogo simples, inicialmente por configuração/seed se não houver decisão sobre telas administrativas.
- Isolar registros por organização em consultas e chaves.
- Oferecer configuração local reproduzível do PostgreSQL e um endpoint de saúde/verificação.

## Fora da v1

- Integrações reais com pagamento, estoque, notificações ou faturamento.
- Webhooks de terceiros, processamento assíncrono e estorno financeiro automatizado.
- Autenticação, gestão de usuários e autorização por perfil até a escolha do mecanismo de identidade.
- Interface visual de administração e editor dinâmico de políticas.
- Fluxos específicos de clientes além da matriz padrão e das opções de configuração confirmadas.

## Sequenciamento inicial

### Walking skeleton

1. Iniciar o PostgreSQL local com `docker compose -f compose.yml up -d` e aguardar o healthcheck.
2. Configurar a conexão da aplicação por variáveis de ambiente; manter credenciais fora do repositório.
3. Criar uma migration Flyway versionada com o esquema mínimo acordado, chaves estrangeiras, restrições e índices iniciais.
4. Implementar e testar `GET /api/v1/health`, retornando sucesso somente quando a aplicação e a conexão necessária estiverem disponíveis, sem expor detalhes internos.

### Próximas três fatias verticais

1. **Criar pedido:** validar organização e itens, calcular valores, persistir pedido/itens e registrar o evento inicial na mesma transação; aplicar idempotência.
2. **Consultar pedido:** obter detalhe com itens e histórico e listar pedidos com paginação/filtro, sempre no contexto da organização.
3. **Transicionar pedido:** validar a matriz de estados, concorrência e idempotência; atualizar pedido e inserir evento atomicamente; responder conflitos de forma explícita.
