# Orderflow

Orderflow é a base de uma plataforma para gestão de pedidos e agendamentos, com proposta *white-label* para organizações operarem com marca e políticas próprias.

> **Estado do projeto:** bootstrap técnico. Hoje há uma aplicação Spring Boot mínima, PostgreSQL local via Compose e um teste de carregamento de contexto. O fluxo de pedidos, autenticação, tenants, migrations, API de negócio e implantação de produção ainda não estão implementados.

## Apresentação do projeto

O objetivo é atender operações que recebem pedidos com regras e etapas diferentes. Retirada, entrega, serviço e produção são modelos possíveis `[Planejado]`; o escopo ainda precisa ser confirmado no brief de produto, que não está neste checkout. O `SPEC.md` disponível trata principalmente de pedidos agendados, capacidade por faixa de horário e perfis `CLIENTE`, `ATENDENTE` e `ADMIN`.

Os diferenciais arquiteturais pretendidos são:

- **White-label:** identidade visual e políticas isoladas e configuráveis por tenant, sem forks ou regras hardcoded `[Planejado]`.
- **Concorrência:** reserva atômica de capacidade para impedir overbooking e conflito `409` em disputas `[Planejado]`.
- **Segurança:** autorização por perfil e tenant, DTOs fechados, logs sanitizados e privilégio mínimo `[Planejado]`.
- **Arquitetura em camadas:** domínio independente de HTTP, Spring, JPA e provedores externos, com adapters substituíveis `[Planejado]`.

Esses diferenciais descrevem o alvo do produto, não capacidades disponíveis no código atual. Pagamentos e custódia financeira estão fora do MVP documentado.

## Estado atual

| Área | Situação observada |
| --- | --- |
| Aplicação | Bootstrap Spring Boot; sem endpoints de negócio ou interface. |
| Banco | Compose executa somente PostgreSQL 17, publicado no loopback; sem entidades ou migrations de negócio. |
| Docker da aplicação | Não há `Dockerfile` nem serviço da aplicação no Compose. |
| Testes | `src/test/.../OrderflowApplicationTests.java` contém apenas `contextLoads`; não há separação entre testes unitários e de integração. |
| Health check HTTP | Não há rota `/health` implementada. O contrato inicial em `API.md` propõe `/api/v1/health`; a rota canônica precisa ser alinhada com `docs/api/API.md`. |
| Segurança e produção | Autenticação, isolamento real de tenant, TLS, backups, CI/CD e monitoramento não estão configurados. |

## Mapa da documentação

| Documento | Conteúdo e disponibilidade |
| --- | --- |
| [SPEC.md](SPEC.md) | Contrato funcional do MVP, estados, permissões e decisões pendentes. |
| [PRODUCT_BRIEF.md](docs/product/PRODUCT_BRIEF.md) | Brief solicitado como fonte de produto; **não encontrado neste checkout**. |
| [ARCHITECTURE.md](docs/architecture/ARCHITECTURE.md) | Arquitetura técnica alvo e decisões de camadas, concorrência e operação. A visão inicial também está em [ARCHITECTURE.md](ARCHITECTURE.md). |
| [DATA_MODEL.md](docs/architecture/DATA_MODEL.md) | Modelo de dados proposto; sem schema aplicado. A proposta inicial também está em [DATA_MODEL.md](DATA_MODEL.md). |
| [API.md](docs/api/API.md) | Contrato REST proposto; endpoints ainda não implementados. A proposta inicial também está em [API.md](API.md). |
| [TEST_PLAN.md](TEST_PLAN.md) | Plano inicial de qualidade e cenários. Separação de testes e automação ainda não estão configuradas. |
| [SECURITY.md](SECURITY.md) | Política de segurança e gate pré-deploy; controles marcados `[Planejado]` não estão ativos. |
| [ADR/](ADR/) | Decisões arquiteturais iniciais. Há registros complementares em [docs/adr/](docs/adr/). |
| [AGENTS.md](AGENTS.md) | Convenções de contribuição e orientações arquiteturais. |
| [docs/](docs/) | Material inicial e documentos de arquitetura, API e decisões. |

## Pré-requisitos

- JDK 25 (Temurin 25.0.5.1+2-tem foi usado na validação local).
- Maven Wrapper incluído no repositório; wrapper configurado para Maven 3.10.0.
- Docker Engine e Docker Compose v2 para subir PostgreSQL local.
- Acesso à internet para baixar dependências Maven e a imagem `postgres:17-alpine`.

O projeto declara Spring Boot 4.1.2, Spring MVC, Spring Data JPA, Bean Validation, Flyway e driver PostgreSQL no [pom.xml](pom.xml). Não há scanner estático, formatador, plugin de cobertura ou pipeline CI configurados no momento.

## Configuração do ambiente

Crie o arquivo local a partir do exemplo:

```bash
cp .env.example .env
```

`.env` e variantes locais são ignorados pelo `.gitignore`. Os valores do exemplo são fictícios e exclusivos para desenvolvimento; não os use em produção. Antes de inserir qualquer segredo real, audite o histórico Git e use o gerenciador de segredos do ambiente de destino.

### Variáveis de ambiente

| Variável | Obrigatória? | Consumidor | Finalidade / exemplo local |
| --- | --- | --- | --- |
| `ORDERFLOW_DB_NAME` | Não; padrão `orderflow` | Compose | Nome do banco no container. |
| `ORDERFLOW_DB_USER` | Sim para Compose | Compose | Usuário local do PostgreSQL (`orderflow_local` no exemplo). |
| `ORDERFLOW_DB_PASSWORD` | Sim para Compose | Compose | Senha local fictícia do PostgreSQL. |
| `ORDERFLOW_DB_PORT` | Não; padrão `5432` | Compose | Porta publicada apenas em `127.0.0.1`. |
| `SPRING_DATASOURCE_URL` | Sim para iniciar aplicação/teste com banco | Processo Spring Boot | JDBC URL, por exemplo `jdbc:postgresql://localhost:5432/orderflow`. |
| `SPRING_DATASOURCE_USERNAME` | Sim para iniciar aplicação/teste com banco | Processo Spring Boot | Credencial da aplicação local. |
| `SPRING_DATASOURCE_PASSWORD` | Sim para iniciar aplicação/teste com banco | Processo Spring Boot | Senha local fictícia da aplicação. |

O Compose lê `ORDERFLOW_*`; o processo Spring Boot lê `SPRING_DATASOURCE_*`. O arquivo `.env` não é carregado automaticamente pelo processo Java. No macOS/Linux, exporte seus valores antes de iniciar a aplicação:

```bash
set -a
. ./.env
set +a
```

Se mudar o nome do banco, usuário, senha ou porta, ajuste também a URL e as credenciais `SPRING_DATASOURCE_*` para que coincidam com o PostgreSQL iniciado pelo Compose. Para uma aplicação containerizada futura, o hostname JDBC deverá usar o nome do serviço na rede interna, não `localhost` `[Planejado]`.

## Execução local

### 1. Iniciar PostgreSQL

O arquivo do Compose se chama `compose.yml` e atualmente define apenas o banco:

```bash
docker compose --env-file .env -f compose.yml up -d postgres
docker compose --env-file .env -f compose.yml ps
docker compose --env-file .env -f compose.yml logs postgres
```

Aguarde o estado `healthy` do healthcheck `pg_isready`. A porta está ligada a `127.0.0.1`; não a exponha para uma rede pública.

### 2. Iniciar a aplicação no host

Com as variáveis exportadas conforme a seção anterior:

```bash
./mvnw spring-boot:run
```

No Windows PowerShell, use `.\mvnw.cmd spring-boot:run` e defina `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` e `SPRING_DATASOURCE_PASSWORD` no ambiente da sessão.

O Compose **não** inicia a aplicação. O servidor usa a porta padrão do Spring Boot, mas não há Controllers ou endpoints de negócio.

### 3. Migrations e health check

- Não há arquivos em `src/main/resources/db/migration/`. Portanto, nenhuma migration de negócio é aplicada atualmente.
- Flyway está declarado como dependência e, após existirem migrations, a execução da aplicação poderá aplicá-las na inicialização com o datasource configurado `[Planejado]`. Não há plugin/comando Maven independente `flyway:migrate` configurado.
- Não existe endpoint HTTP `/health`. O contrato inicial em [API.md](API.md) propõe `GET /api/v1/health`, mas o contrato detalhado [docs/api/API.md](docs/api/API.md) ainda não o inclui. A rota e o comportamento precisam ser alinhados antes da implementação.

Após a implementação e confirmação da rota, o smoke check correspondente poderá ser:

```bash
# [Planejado] — exemplo conforme a proposta inicial; não responde no estado atual.
curl -i http://localhost:8080/api/v1/health
```

### 4. Encerrar PostgreSQL

```bash
docker compose --env-file .env -f compose.yml down
```

Esse comando preserva o volume local. Evite `down -v`: removeria permanentemente os dados do volume de desenvolvimento.

## Build, testes e qualidade

O comando Maven atualmente configurado para executar testes é `./mvnw test`. Com o estado atual, ele executa somente `OrderflowApplicationTests.contextLoads` e requer PostgreSQL acessível com as variáveis `SPRING_DATASOURCE_*` exportadas. Não há suites unitária e de integração separadas.

| Objetivo | Comando disponível | Situação |
| --- | --- | --- |
| Executar a suíte atual | `./mvnw test` | Um teste de contexto; depende do datasource. |
| Build Maven com testes | `./mvnw clean verify` | Executa o lifecycle Maven e a suíte atual; depende do datasource para o teste de contexto. |
| Gerar pacote sem executar testes | `./mvnw -DskipTests package` | Build técnico, **não** é evidência de testes aprovados. |
| Testes unitários separados | — | `[Planejado]` Não há classes ou seletor de testes unitários configurados. |
| Testes de integração por categoria | — | `[Planejado]` Não há suite API/integração separada; o teste atual apenas carrega o contexto. |
| Análise estática / formatação / cobertura | — | `[Planejado]` Não há plugins ou comandos configurados no `pom.xml`. |

Não há scripts de build/teste além do Maven Wrapper, nem diretório `scripts/` ou workflow de CI no repositório. Ao introduzir verificações estáticas ou suites separadas, documente os comandos executáveis e inclua-os no pipeline antes de tratá-los como gates.

## Execução via Docker

**Disponível hoje:** PostgreSQL local via `docker compose --env-file .env -f compose.yml up -d postgres`.

**[Planejado]** Build da aplicação em imagem, serviço da aplicação no Compose, configuração de healthcheck HTTP, rede interna, aplicação de migrations em release e perfil de deploy. Não há `Dockerfile`; portanto, `docker compose up` não sobe o Orderflow completo.

## Deploy e operação em produção

O repositório ainda não contém configuração de produção. Antes de qualquer release:

- [ ] Criar imagem de aplicação reproduzível e executar como usuário não privilegiado; não promover o Compose de desenvolvimento diretamente.
- [ ] Manter aplicação e PostgreSQL em rede privada; banco sem porta pública e com usuário runtime de privilégio mínimo, separado do usuário de migration.
- [ ] Configurar proxy reverso com HTTPS/SSL, redirecionamento HTTP→HTTPS, certificados renováveis, security headers e CORS restrito.
- [ ] Injetar credenciais por secret manager; não incluir segredos em imagem, Git, logs ou variáveis de build.
- [ ] Revisar e executar migrations com backup prévio e plano de rollback compatível com dados já gravados.
- [ ] Automatizar backups criptografados e testar restauração em ambiente isolado; definir e aprovar RPO/RTO.
- [ ] Configurar logs estruturados e sanitizados, métricas e alertas de disponibilidade, latência, erros e saúde do banco.
- [ ] Implementar health/readiness endpoint sem expor detalhes internos e testar a verificação no balanceador/orquestrador `[Planejado]`.
- [ ] Executar testes de autorização/IDOR, concorrência, dependências e segurança; registrar exceções com responsável e prazo.
- [ ] Validar limites de tráfego, resposta a incidentes, retenção de dados e requisitos legais antes de habilitar clientes.

## Contribuição e fluxo Git

1. Atualize sua branch a partir de `main` e crie uma branch curta: `feat/<assunto>`, `fix/<assunto>`, `docs/<assunto>` ou `chore/<assunto>`.
2. Trabalhe em uma fatia pequena e revisável; mantenha domínio independente de framework e use DTOs na borda HTTP.
3. Atualize os contratos/documentos afetados. Não altere migrations já aplicadas em ambientes compartilhados; publique uma migration nova.
4. Execute `./mvnw test` com PostgreSQL local disponível e registre resultados e limitações reais. Não afirme que teste, scanner ou endpoint passou se não foi executado.
5. Abra Pull Request direcionado a `main`, com contexto, risco, testes executados e evidências; solicite revisão antes do merge.
6. Use mensagens de commit em português do Brasil, não inclua segredos, dados reais ou artefatos de build e mantenha a branch sincronizada com `main`.

## Por que fizemos assim

Um README orientado à operação reduz o tempo de onboarding porque separa o que já funciona do que ainda precisa ser construído, informa exatamente quais variáveis cada componente consome e oferece uma sequência repetível para preparar o banco, executar a aplicação e validar mudanças. Para cada novo cliente, essa clareza evita configuração improvisada, exposição de credenciais e expectativas incorretas sobre recursos de produção que ainda não existem.
