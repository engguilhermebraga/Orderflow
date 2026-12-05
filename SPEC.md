# SPEC — Contrato funcional do Orderflow MVP

> **Status:** contrato funcional de referência, com parâmetros de negócio pendentes de validação.
> **Idioma dos identificadores:** português para a documentação; nomes técnicos do sistema permanecem em inglês.

## 1. Escopo e fontes

O Orderflow pretende oferecer a organizações uma plataforma *white-label* para cadastro de catálogo, disponibilidade e gestão de pedidos agendados. Este contrato cobre o fluxo funcional do MVP proposto e define comportamento esperado e verificações.

**Fonte solicitada indisponível:** `docs/product/PRODUCT_BRIEF.md` não existe neste checkout. A implementação atual cobre disponibilidade/configuração, listagem e transições de pedidos, criação de pedido agendado, detalhe com escopo do cliente, cálculo de preço de catálogo e reserva concorrente. O IdP de produção e a leitura de eventos por endpoint ainda não foram implementados; não há integração com provedor financeiro.

**Base de descoberta:** leitura das fontes acima, inventário de `src/` e busca por migrations em `src/main/resources/db/migration/`.

**Itens de escopo identificados:** cadastro/autorização de perfis, catálogo, disponibilidade/faixas de horário, criação de pedido agendado, controle de capacidade/conflito, acompanhamento e gestão administrativa. Esta fatia adiciona registro idempotente de intenções de custódia, sem integração de pagamento ou movimentação real de fundos.

Este arquivo consolida o contrato funcional. As regras marcadas como proposta ou ambiguidade precisam de aprovação de produto antes de serem tratadas como parâmetros imutáveis ou traduzidas para schema.

## 2. Perfis de acesso e matriz de permissões (RBAC)

Os perfis são escopados à organização/tenant. A fatia de pedidos aplica a matriz para listar e transicionar usando um principal confiável e associação ativa no tenant. O IdP e a validação de token ainda não foram escolhidos/configurados; sem um principal confiável, as rotas falham fechadas. O tenant nunca vem de um `tenantId` arbitrário informado pelo cliente.

| Perfil | Pedidos — Criar | Pedidos — Ler | Pedidos — Atualizar | Pedidos — Cancelar | Catálogo e disponibilidade |
| --- | --- | --- | --- | --- | --- |
| `CLIENTE` | Criar pedido para si | Ler somente os próprios pedidos e seus eventos | Alterar dados permitidos e faixa de horário somente nos estados e prazo autorizados, com nova validação de disponibilidade | Cancelar pedido próprio somente antes do prazo limite e antes de entrar em preparação | Ler itens e horários disponíveis; não criar, alterar ou bloquear |
| `ATENDENTE` | Criar em nome de cliente somente se a operação delegada estiver habilitada; registrar quem solicitou e quem lançou | Ler fila e pedidos do tenant ao qual pertence | Executar transições operacionais e registrar observações; não editar silenciosamente valores ou histórico | Cancelar pedido ativo com motivo e trilha de auditoria, conforme política | Ler catálogo e disponibilidade; não alterar política nem bloquear horários |
| `ADMIN` | Criar em nome de cliente como ação administrativa auditada | Ler pedidos, catálogo e disponibilidade do próprio tenant | Corrigir dados operacionais, administrar catálogo, capacidade, bloqueios e parâmetros autorizados; toda alteração deve ser auditada | Cancelar pedido ativo com motivo; não apagar nem reescrever histórico | Criar, consultar, alterar e desativar catálogo; configurar capacidade e bloquear/liberar horários no tenant |

### Cadastro e administração de acessos

| Perfil | Criar acesso | Consultar acesso | Atualizar acesso | Revogar acesso |
| --- | --- | --- | --- | --- |
| `CLIENTE` | Cadastro próprio somente se habilitado pelo produto; forma ainda não definida | Consultar os próprios dados de perfil | Atualizar dados próprios permitidos | Solicitar encerramento da própria conta; efeito e retenção pendentes |
| `ATENDENTE` | Não | Não administra acessos | Não administra acessos | Não |
| `ADMIN` | Convidar/cadastrar usuários no próprio tenant e atribuir perfil permitido | Consultar usuários do próprio tenant | Atualizar perfil/vínculo conforme política e auditoria | Desativar acessos do próprio tenant; não apagar trilha histórica |

### Limites da autorização

- Nenhum perfil pode consultar ou alterar dados de outro tenant.
- `CLIENTE` não pode alterar estado operacional, total calculado ou ator associado ao pedido.
- `ATENDENTE` não pode alterar marca, política, capacidade ou histórico.
- `ADMIN` não pode apagar eventos, reescrever uma transição anterior nem movimentar fundos por edição manual.
- A criação delegada por `ATENDENTE` ou `ADMIN` deve identificar o cliente e o operador responsável; o modelo de identidade para isso permanece pendente.

## 3. Requisitos funcionais

Os marcadores abaixo distinguem implementação da fatia atual de requisitos ainda pendentes; `[Parcial]` indica que parte do requisito está implementada, sem cobrir todo o escopo.

| ID | Requisito | Regra associada |
| --- | --- | --- |
| **RF-001** `[Planejado]` | O sistema deve permitir provisionar usuários e atribuir `CLIENTE`, `ATENDENTE` ou `ADMIN` dentro de um tenant. | `ADMIN` só administra acessos de seu tenant; processo de cadastro próprio, IdP e autorização de `ADMIN` permanecem pendentes. |
| **RF-002** `[Parcial]` | O sistema deve reconhecer os perfis `CLIENTE`, `ATENDENTE` e `ADMIN` e aplicar autorização por ação e tenant. | Principal confiável e associação ativa são verificados nos fluxos atuais; IdP e todas as ações RBAC ainda estão pendentes. Uma requisição fora do escopo não revela se o recurso existe. |
| **RF-003** `[Parcial]` | O sistema deve permitir manter itens de catálogo por tenant, incluindo descrição, preço, moeda e situação de disponibilidade. | V3 persiste preço, moeda e atividade; CRUD/listagem do catálogo continuam `[Planejado]`. Item inativo não entra em novo pedido e os pedidos preservam snapshot. |
| **RF-004** `[Parcial]` | O sistema deve disponibilizar faixas de horário dentro do calendário e fuso horário do tenant. | Consulta e validação de novas reservas aplicam horário, fuso, bloqueios e antecedência; outros fluxos de calendário permanecem pendentes. |
| **RF-005** `[Parcial]` | O sistema deve permitir que `ADMIN` configure capacidade máxima e bloqueios por faixa de horário. | Configuração e bloqueios estão disponíveis; gestão completa de capacidade e resolução de pedidos existentes permanece pendente. |
| **RF-006** `[Implementado nesta fatia]` | O sistema deve permitir criar pedido agendado com itens válidos, quantidade, faixa de horário e dados estritamente necessários do solicitante. | O pedido começa em `PENDENTE`; preço e total vêm do catálogo no servidor; quantidade, nome, SKU e preço ficam como snapshot. |
| **RF-007** `[Implementado e validado em PostgreSQL 17 descartável]` | O sistema deve reservar capacidade de forma concorrente e impedir overbooking. | A criação só é aceita se houver capacidade no momento da reserva. Requisições concorrentes não ultrapassam o limite configurado. |
| **RF-008** `[Implementado nesta fatia]` | O sistema deve rejeitar criação quando a faixa estiver esgotada, bloqueada ou fora da antecedência permitida. | A resposta informa indisponibilidade sem criar pedido parcial nem reservar capacidade. |
| **RF-009** `[Parcial]` | O sistema deve permitir consultar o estado e os dados autorizados do pedido. | `CLIENTE` consulta somente seus pedidos; `ATENDENTE` e `ADMIN` consultam pedidos do próprio tenant. Endpoint de eventos continua `[Planejado]`. |
| **RF-010** `[Planejado]` | O sistema deve permitir ao cliente solicitar alteração dos campos elegíveis antes do prazo limite. | Revalidar catálogo, capacidade, prazo e preço. Uma alteração que não puder ser concluída não pode deixar o pedido parcialmente modificado nem liberar a reserva original. |
| **RF-011** `[Parcial]` | O sistema deve permitir cancelamento conforme perfil, estado e prazo definidos neste contrato. | Fluxos existentes liberam capacidade, registram ator/instante/motivo e movem o pedido a `CANCELADO`; regras completas continuam pendentes de validação. |
| **RF-012** `[Parcial]` | O sistema deve permitir que `ATENDENTE` confirme pedidos e avance sua execução até `CONCLUIDO`. | Transições implementadas seguem a máquina de estados e gravam evento; critérios operacionais finais continuam pendentes. |
| **RF-013** `[Parcial]` | O sistema deve permitir que `ADMIN` bloqueie uma faixa e visualize pedidos ativos nela. | Bloqueios impedem novas reservas; resolução/comunicação dos pedidos afetados continua pendente. |
| **RF-014** `[Parcial]` | O sistema deve manter histórico cronológico de criação, atualização, transição, cancelamento e ação administrativa. | Criação/transições inserem eventos na mesma transação; endpoint de consulta e cobertura de todas as ações administrativas continuam `[Planejado]`. |
| **RF-015** `[Planejado]` | O sistema deve aplicar configuração *white-label* por tenant sem alterar regras comuns do produto. | Configuração visual e parâmetros de negócio permitidos não concedem autorização. Alterações são validadas e auditadas. |
| **RF-016** `[Implementado sem movimentação financeira]` | O MVP não deve exigir pagamento para criar ou confirmar um pedido, nem receber/reter fundos. | `custody_action` registra `RELEASE_REQUESTED` ao concluir e `REFUND_REQUESTED` ao cancelar como intenções internas. Não há provedor, webhook, liquidação, tabela `escrow` ou movimentação real de fundos. |

## 4. Requisitos não funcionais

Os valores de carga, desempenho e disponibilidade abaixo são metas iniciais para validação; não são evidências de capacidade atual.

| ID | Requisito não funcional | Critério de verificação |
| --- | --- | --- |
| **RNF-001** | A consulta de horários e a criação de pedido devem ter resposta percebida como rápida. | Meta inicial: p95 inferior a 2 segundos sob perfil de carga a ser aprovado e registrado antes do teste de desempenho. |
| **RNF-002** | A reserva de capacidade deve ser correta sob concorrência. | Em teste concorrente com capacidade `C`, nenhum interleaving pode resultar em mais de `C` pedidos ativos reservando a faixa. |
| **RNF-003** | Toda mudança relevante deve ser auditável. | 100% das criações, alterações, bloqueios, cancelamentos e transições registram ator/origem, data/hora e ação; correções não apagam o valor anterior do histórico. |
| **RNF-004** | O sistema deve impedir acesso entre tenants e elevação de privilégio. | Testes de autorização cobrem leitura, escrita, listagem, cancelamento e IDs conhecidos de outros tenants; zero dados cross-tenant são retornados. |
| **RNF-005** | A API não deve confiar em dados calculados ou campos de autorização fornecidos pelo cliente. | Totais são derivados de dados válidos do catálogo e campos não permitidos não alteram tenant, perfil, estado ou ator. |
| **RNF-006** | O produto deve suportar configuração *white-label* segura. | Configurações globais/operacionais são fornecidas por parâmetros ou variáveis de ambiente; configurações de negócio e marca são isoladas por tenant, validadas e não contêm segredos versionados. |
| **RNF-007** | O sistema deve preservar integridade em falhas e retries. | Falha durante criação/alteração não deixa pedido ou reserva parcial; repetição de comando não duplica pedido nem transição. |
| **RNF-008** | Erros e logs não devem expor dados sensíveis. | Respostas não contêm stack trace, SQL, credenciais ou dados de outro tenant; logs minimizam PII e nunca armazenam credenciais ou dados de cartão. |

## 5. Regras de negócio críticas

Parâmetros operacionais ainda dependem de validação de produto. As regras já implementadas nesta fatia são identificadas por status na tabela; o que não tiver status explícito permanece `[Planejado]`.

| ID | Regra |
| --- | --- |
| **RN-001** `[Parcial]` | Cada faixa possui capacidade máxima configurada por tenant. A capacidade conta pedidos ativos nos estados `PENDENTE`, `CONFIRMADO` e `EM_PREPARACAO`; um pedido cancelado libera a reserva. `CONCLUIDO` não consome capacidade futura. Unidade e expiração de reservas pendentes aguardam decisão. |
| **RN-002** `[Implementado com parâmetros por tenant]` | A criação respeita `minimumLeadTime` relativo ao horário local do tenant. Um horário anterior ao limite calculado não pode ser reservado. Os valores e o fuso são configurados pelo tenant; política de mudança de horário de verão ainda requer validação operacional. |
| **RN-003** `[Implementado e validado em PostgreSQL 17 descartável]` | A reserva valida disponibilidade e incrementa a ocupação como uma única decisão lógica. Se duas ou mais requisições disputarem a última vaga, no máximo uma obtém a vaga; as demais recebem indisponibilidade/conflito, sem pedido parcial. |
| **RN-004** `[Implementado nesta fatia]` | Quando a capacidade estiver esgotada, o horário deixa de aceitar novos pedidos. O cliente recebe informação de indisponibilidade e pode consultar outra faixa; não há fila de espera no escopo inicial. |
| **RN-005** `[Parcial]` | Quando `ADMIN` bloquear uma faixa, novas reservas para essa faixa são recusadas. Pedidos existentes não são cancelados automaticamente; resolução explícita continua pendente. |
| **RN-006** | `CLIENTE` pode alterar somente campos permitidos enquanto o pedido não iniciou preparação e antes do prazo limite. Alterar horário revalida capacidade e antecedência; alterar itens revalida disponibilidade e mostra o novo total para aceite. |
| **RN-007** | `CLIENTE` pode cancelar pedido próprio enquanto não iniciou preparação e antes do prazo limite configurado. Após esse prazo ou após `EM_PREPARACAO`, o cliente pode solicitar suporte, mas não cancelar diretamente. |
| **RN-008** | `ATENDENTE` pode cancelar pedido ativo por motivo operacional; `ADMIN` pode cancelar pedido ativo por intervenção administrativa. Ambos devem informar motivo e manter histórico. Nenhum perfil pode cancelar `CONCLUIDO` por transição comum. |
| **RN-009** | O `ADMIN` pode reduzir capacidade ou bloquear uma faixa, mas a mudança não apaga reservas. Se a ocupação existente exceder a nova capacidade, novas reservas ficam indisponíveis e os pedidos afetados devem ser apresentados para resolução; o sistema não escolhe clientes para cancelar automaticamente. |
| **RN-010** `[Implementado sem movimentação financeira]` | Pagamento/custódia não é pré-condição para criar ou confirmar. A aplicação grava intenções de liberação/estorno ao concluir/cancelar, mas não captura, retém, libera nem estorna fundos na v1. A movimentação real exige provedor, reconciliação, autorização e conformidade legal. |
| **RN-011** `[Implementado para criação]` | Todo cálculo monetário usa preço vigente do catálogo no momento da criação. O pedido guarda snapshot para que mudanças futuras de catálogo não reescrevam pedidos anteriores; alteração de pedido ainda não está implementada. |
| **RN-012** | Alterações administrativas em dados de pedido, capacidade ou disponibilidade exigem ator identificado, instante e motivo; não podem reescrever o histórico existente. |

## 6. Ciclo de vida e máquina de estados do pedido

O estado inicial do pedido aceito para processamento é `PENDENTE`. A máquina abaixo contém somente os cinco estados definidos para o contrato atual.

```mermaid
stateDiagram-v2
    [*] --> PENDENTE: sistema cria pedido e reserva vaga

    PENDENTE --> CONFIRMADO: ATENDENTE confirma
    PENDENTE --> CANCELADO: CLIENTE cancela antes do prazo
    PENDENTE --> CANCELADO: ATENDENTE ou ADMIN cancela com motivo

    CONFIRMADO --> EM_PREPARACAO: ATENDENTE inicia preparação
    CONFIRMADO --> CANCELADO: CLIENTE cancela antes do prazo e antes da preparação
    CONFIRMADO --> CANCELADO: ATENDENTE ou ADMIN cancela com motivo

    EM_PREPARACAO --> CONCLUIDO: ATENDENTE conclui
    EM_PREPARACAO --> CANCELADO: ATENDENTE ou ADMIN cancela por exceção, com motivo

    CANCELADO --> [*]
    CONCLUIDO --> [*]
```

### Regras de transição

| Estado atual | Próximo estado | Quem pode disparar | Condições |
| --- | --- | --- | --- |
| Novo | `PENDENTE` | Sistema | Pedido validado, vaga reservada e gravação completa. |
| `PENDENTE` | `CONFIRMADO` | `ATENDENTE` | Pedido válido, tenant autorizado e capacidade ainda reconhecida como reservada. |
| `PENDENTE` | `CANCELADO` | `CLIENTE` | Pedido próprio, com motivo, estritamente antes de `scheduledStartAt - cancellation_cutoff_minutes` e antes da preparação. |
| `PENDENTE` | `CANCELADO` | `ATENDENTE`, `ADMIN` | Motivo obrigatório; ação registrada. |
| `CONFIRMADO` | `EM_PREPARACAO` | `ATENDENTE` | Início real da execução; não aceitar depois de cancelado. |
| `CONFIRMADO` | `CANCELADO` | `CLIENTE` | Pedido próprio, com motivo, estritamente antes de `scheduledStartAt - cancellation_cutoff_minutes` e antes de preparação. |
| `CONFIRMADO` | `CANCELADO` | `ATENDENTE`, `ADMIN` | Motivo obrigatório e evento de auditoria. |
| `EM_PREPARACAO` | `CONCLUIDO` | `ATENDENTE` | Execução concluída conforme critério do MVP a aprovar. |
| `EM_PREPARACAO` | `CANCELADO` | `ATENDENTE`, `ADMIN` | Exceção operacional, motivo obrigatório, liberação da vaga e intenção interna de estorno. |
| `CANCELADO` | — | Ninguém | Estado terminal; não reabrir. |
| `CONCLUIDO` | — | Ninguém | Estado terminal; correção exige registro compensatório, não reescrita. |

É proibido saltar estados, reabrir pedidos cancelados/concluídos, fazer `CLIENTE` avançar estado operacional, ou registrar cancelamento sem autorização e trilha de auditoria. Rejeição operacional não possui estado próprio nesta máquina; por enquanto deve ser representada por cancelamento de `PENDENTE` com motivo, decisão que requer validação de produto.

Toda transição de cancelamento válida libera a capacidade da faixa; `CONCLUIDO` também deixa de consumir capacidade. Conclusão registra intenção `RELEASE_REQUESTED`; cancelamento registra `REFUND_REQUESTED`. Essas intenções não afirmam que houve liquidação ou estorno financeiro.

## 7. Jornadas principais e critérios de aceite

Os cenários abaixo são critérios do produto. Esta fatia tem testes unitários e de integração em H2 e validação de concorrência/migrations em PostgreSQL 17 descartável; fluxos ainda não implementados permanecem critérios futuros.

### 7.1 Consultar catálogo e disponibilidade

**Prioridade:** P1 — pré-condição para o fluxo de agendamento.
**Teste independente:** consultar itens e faixas com um tenant e verificar disponibilidade sem criar pedido.

- **Dado** um `CLIENTE` autenticado no tenant e uma faixa futura, **quando** consultar o catálogo e horários, **então** deve receber somente itens ativos e faixas não bloqueadas com capacidade disponível.
- **Dado** um horário passado, bloqueado ou abaixo de `minimumLeadTime`, **quando** o cliente consultar ou selecionar essa faixa, **então** o sistema deve informar que não está disponível.
- **Exceção:** não revelar catálogo privado nem disponibilidade de outro tenant.

### 7.2 Criar pedido agendado

**Prioridade:** P1 — principal entrega de valor do MVP.
**Teste independente:** criar uma reserva em faixa disponível e verificar pedido, capacidade e snapshot.

- **Dado** um `CLIENTE` autorizado, itens ativos e uma faixa com vaga e antecedência válida, **quando** enviar um pedido com os dados requeridos, **então** o sistema deve calcular valores, reservar capacidade e criar `PENDENTE` com snapshot dos itens e evento inicial.
- **Dado** que o cliente envie preço ou total diferente do catálogo, **quando** criar o pedido, **então** esses valores não devem ser usados como fonte de verdade.
- **Dado** que o pedido esteja dentro do MVP documentado, **quando** for criado ou confirmado, **então** não deve ser exigido pagamento nem movimentado qualquer fundo.
- **Exceção:** item inativo, quantidade inválida, faixa cheia/bloqueada, antecedência insuficiente, falha de persistência ou falta de autorização rejeitam a operação sem reserva/pedido parcial.

### 7.3 Trava de conflito e esgotamento de capacidade

**Prioridade:** P1 — evita overbooking e conflito operacional.
**Teste independente:** concorrer por vagas limitadas e comparar pedidos aceitos com a capacidade configurada.

- **Dado** uma faixa com capacidade `C` e menos de `C` pedidos ativos, **quando** `N` solicitações concorrentes disputarem as vagas restantes, **então** no máximo `C` pedidos ativos devem ser aceitos no total.
- **Dado** uma faixa já esgotada, **quando** outro cliente tentar reservar, **então** a operação deve ser recusada com indisponibilidade e sem pedido ativo.
- **Dado** que uma reserva foi cancelada validamente, **quando** um cliente consultar a faixa, **então** a vaga liberada pode voltar a ser ofertada se não estiver bloqueada.
- **Exceção:** falha ou timeout durante a criação não pode liberar/duplicar capacidade de forma ambígua; a operação deve ser consultável/idempotente.

### 7.4 Acompanhar e operar o pedido

**Prioridade:** P1 — permite executar o serviço e dar visibilidade ao cliente.
**Teste independente:** percorrer as transições autorizadas e consultar o histórico resultante.

- **Dado** um pedido próprio, **quando** `CLIENTE` consultar seu andamento, **então** deve receber estado atual e histórico permitido.
- **Dado** um pedido `PENDENTE` de seu tenant, **quando** `ATENDENTE` confirmar, **então** o estado muda para `CONFIRMADO` e o histórico registra ator, instante e transição.
- **Dado** um pedido `CONFIRMADO`, **quando** `ATENDENTE` iniciar e concluir a preparação, **então** as transições devem ocorrer em ordem `EM_PREPARACAO` e `CONCLUIDO`.
- **Exceção:** transição fora de sequência, estado terminal ou ator sem permissão não altera estado nem histórico.

### 7.5 Alterar ou cancelar pedido

**Prioridade:** P1 — necessário para correção e exceções no ciclo de agendamento.
**Teste independente:** alterar e cancelar pedidos antes/depois dos limites, verificando estado e capacidade.

- **Dado** um pedido próprio ainda elegível e dentro do prazo, **quando** `CLIENTE` solicitar alteração para uma faixa válida, **então** o sistema deve verificar a nova capacidade antes de trocar a reserva e atualizar o snapshot/preço após aceite.
- **Dado** que a nova faixa esteja cheia ou bloqueada, **quando** a alteração for solicitada, **então** a alteração deve ser recusada e a reserva/dados originais devem permanecer intactos.
- **Dado** um pedido próprio antes do limite e não iniciado, **quando** `CLIENTE` cancelar, **então** o pedido deve ir a `CANCELADO`, liberar capacidade e registrar a ação.
- **Exceção:** após o limite, em preparação ou sem vínculo com o pedido, o cliente não pode cancelar diretamente; `ATENDENTE`/`ADMIN` só podem cancelar conforme motivo e trilha definidos.

### 7.6 Administrar catálogo, horários e bloqueios

**Prioridade:** P2 — prepara o tenant e controla sua operação.
**Teste independente:** administrar catálogo/capacidade e verificar que bloqueios afetam novas reservas sem apagar as existentes.

- **Dado** um `ADMIN` do tenant, **quando** criar ou alterar item, capacidade ou bloqueio, **então** a mudança deve valer somente para novas operações conforme sua vigência e ser auditada.
- **Dado** uma faixa bloqueada com pedidos já existentes, **quando** `ADMIN` confirmar o bloqueio, **então** novas reservas devem ser negadas e pedidos existentes devem permanecer visíveis para resolução explícita.
- **Exceção:** `CLIENTE` ou `ATENDENTE` não podem alterar parâmetros administrativos; bloqueio não pode cancelar clientes silenciosamente.

### 7.7 Cadastrar e administrar acessos

**Prioridade:** P1 — necessário para aplicar a matriz RBAC com identidade vinculada ao tenant.
**Teste independente:** provisionar um usuário com um perfil e verificar que somente as permissões daquele perfil são concedidas.

- **Dado** um `ADMIN` autorizado em um tenant, **quando** convidar/cadastrar um usuário com perfil permitido, **então** o novo acesso deve ficar vinculado somente àquele tenant e a ação deve ser auditada.
- **Dado** um usuário de outro tenant ou perfil sem permissão administrativa, **quando** tentar criar, alterar ou revogar acessos, **então** a operação deve ser negada sem revelar nem modificar usuários fora do escopo.
- **Exceção:** cadastro público, escolha do IdP e delegação de papel `ADMIN` dependem de aprovação explícita e não devem ser presumidos pelo sistema.

## 8. Ambiguidades identificadas e decisões pendentes

O arquivo `docs/product/PRODUCT_BRIEF.md`, solicitado como fonte de verdade, não está presente. As decisões abaixo precisam de validação antes de implementar regras e modelo de dados:

1. **Capacidade, faixa e antecedência — [NEEDS CLARIFICATION: qual é a unidade e o valor da capacidade por faixa (pedidos, pessoas ou itens), a duração/fuso da faixa, o `minimumLeadTime`, e quando uma reserva em `PENDENTE` expira? Ao bloquear uma faixa ocupada ou reduzir sua capacidade, quais alternativas e comunicações são exigidas?]**
2. **Alteração e cancelamento — [NEEDS CLARIFICATION: qual prazo limite relativo ao horário agendado, quais campos o cliente pode alterar em `PENDENTE`/`CONFIRMADO`, como deve ocorrer o aceite de diferença de preço, e quais exceções permitem cancelar após esse prazo ou durante `EM_PREPARACAO`?]**
3. **Pagamento/custódia — decisão desta fatia:** permitido somente persistir intenções pendentes de liberação/estorno, sem provedor ou fundos reais. Qualquer integração efetiva, titularidade, captura, liquidação, reembolso, disputa e requisitos legais continua pendente de decisão.

Outras decisões que devem ser registradas junto à aprovação:

- Qual identidade/IdP e processo de cadastro vinculam usuários a `CLIENTE`, `ATENDENTE`, `ADMIN` e tenant?
- Um atendente pode criar pedido em nome do cliente? Como o cliente comprova aceite?
- Como o produto representa recusa operacional se o conjunto de estados não inclui `RECUSADO`?
- Que evidência define `CONCLUIDO`; quais janelas e canais de notificação são obrigatórios?
- Alterações de catálogo afetam apenas novos pedidos? Qual política de preço em alteração de pedido existente?
- Quais retenção, privacidade, disponibilidade, carga e recuperação são requisitos do MVP?

## 9. Critérios de sucesso do MVP

Metas propostas a validar com produto e operação:

- **SC-001:** em testes com concorrência, nenhuma faixa aceita mais pedidos ativos do que sua capacidade configurada; para capacidade `C=10`, 100 tentativas simultâneas resultam em no máximo 10 reservas.
- **SC-002:** 100% das tentativas de reserva em faixa bloqueada, passada ou esgotada são recusadas sem pedido/reserva parcial.
- **SC-003:** 100% das criações, alterações, cancelamentos e transições têm evento consultável com ator/origem e instante.
- **SC-004:** 100% dos testes de isolamento negam leitura/escrita entre tenants, inclusive quando o solicitante conhece o identificador do pedido.
- **SC-005:** p95 da consulta de disponibilidade e submissão de pedido fica abaixo de 2 segundos no perfil de carga aprovado antes do teste.
- **SC-006:** clientes conseguem acompanhar o estado do próprio pedido; operadores conseguem concluir o fluxo válido sem transições manuais ou perda de histórico.

## 10. Entidades conceituais

São conceitos funcionais; sua implementação persistente e os respectivos estados estão descritos em [docs/architecture/DATA_MODEL.md](docs/architecture/DATA_MODEL.md):

- **Tenant:** organização dona de configuração, usuários, catálogo e faixas.
- **Usuário/perfil:** identidade vinculada a um tenant com um dos papéis `CLIENTE`, `ATENDENTE` ou `ADMIN`.
- **CatalogItem:** item comercial com preço/moeda e estado de disponibilidade.
- **Faixa de horário:** período reservável, com capacidade, antecedência e bloqueio administrativo.
- **Pedido:** solicitação agendada com estado, cliente, tenant, faixa e total calculado.
- **OrderItem:** snapshot do item, quantidade e valor aceito pelo cliente.
- **Evento do pedido:** registro de criação, alteração, transição, cancelamento ou ação administrativa.

Não há integração de pagamento nem migrations de `payment`/`escrow` no escopo MVP. `custody_action` existente registra apenas intenções internas, sem movimentação de fundos.

## 11. Por que fizemos assim

Formalizar a máquina de estados antes de modelar o banco define quais estados realmente existem, quem pode produzi-los, quais são terminais e quando a capacidade da faixa é reservada ou liberada. Sem esse acordo, o schema tende a cristalizar estados redundantes, permitir transições impossíveis ou tornar ambíguo o cancelamento após confirmação.

Os critérios de aceite em formato Dado/Quando/Então convertem regras de agenda, concorrência, permissão e cancelamento em cenários verificáveis. Eles também revelam lacunas — como unidade de capacidade, expiração de pedidos pendentes e pagamento antes da confirmação — antes que virem constraints, índices ou migrations difíceis de alterar.

As migrations e o fluxo inicial de criação já existem. Este contrato registra o estado implementado sem tratar parâmetros ainda pendentes como decisões definitivas; novas regras e integrações devem ser aprovadas antes de ampliar o schema.
