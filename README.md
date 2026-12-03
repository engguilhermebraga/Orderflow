# Orderflow

Base white-label para gestão do ciclo de vida de pedidos, estruturada para manter o domínio independente de clientes e integrações específicas. O repositório está na fase inicial: neste momento contém o esqueleto da aplicação Spring Boot, a configuração local do PostgreSQL e a documentação do MVP; as funcionalidades de pedidos ainda serão implementadas.

## Stack

- Java 21
- Spring Boot 4.1.2
- Maven Wrapper
- PostgreSQL 17
- Spring Data JPA, Flyway, Spring MVC e Bean Validation

## Documentação

- [Escopo do MVP](docs/01-escopo-mvp.md): atores, entidades, estados e plano do walking skeleton.
- [Arquitetura de dados](docs/02-arquitetura-dados.md): modelo relacional, transações, concorrência e segurança.
- [Contratos da API](docs/03-contratos-api.md): endpoints e DTOs propostos, status HTTP e erros.
- [Instruções para agentes](AGENTS.md): idioma, arquitetura, segurança e qualidade.

As regras que ainda dependem de decisão de produto estão identificadas como pendentes nos documentos.

## Pré-requisitos

- JDK 21.
- Docker com Docker Compose.
- Acesso à internet para baixar dependências Maven e a imagem do PostgreSQL.
- Node.js e `npx` apenas se for usar o servidor MCP do PostgreSQL no Copilot.

## PostgreSQL local

Defina as variáveis no terminal onde executará o Docker Compose e a aplicação. Use credenciais locais próprias; não as salve em arquivos versionados.

```bash
export ORDERFLOW_DB_NAME=orderflow
export ORDERFLOW_DB_USER=orderflow
export ORDERFLOW_DB_PASSWORD='defina-uma-senha-local'
export ORDERFLOW_DB_PORT=5432
```

Inicie o banco e aguarde o healthcheck:

```bash
docker compose -f compose.yml up -d
docker compose -f compose.yml ps
```

O Compose publica a porta somente no loopback (`127.0.0.1`). Para encerrar o serviço sem remover o volume de dados:

```bash
docker compose -f compose.yml down
```

Para apagar também os dados persistidos, remova o volume nomeado `orderflow-postgres-data` conscientemente; essa operação é destrutiva.

## Aplicação e testes

A aplicação ainda não possui migrations ou endpoints de negócio. Quando a configuração de datasource e o walking skeleton forem implementados, os comandos esperados serão:

```bash
./mvnw test
./mvnw spring-boot:run
```

Até então, `./mvnw test` executa apenas o teste inicial de carregamento de contexto. A conexão da aplicação deve ser configurada por variáveis `SPRING_DATASOURCE_*`; não há credenciais ou configuração de banco embutidas na aplicação.

## Servidor MCP do PostgreSQL no Copilot

O arquivo `.mcp.json` configura o DBHub publicado como servidor MCP nativo do Copilot. Ele requer `ORDERFLOW_MCP_DSN` no ambiente herdado pelo VS Code. A configuração expõe somente `search_objects`, para descoberta de esquema; não habilita execução SQL.

Exemplo de configuração no terminal que iniciará o VS Code:

```bash
export ORDERFLOW_MCP_DSN="postgresql://${ORDERFLOW_DB_USER}:${ORDERFLOW_DB_PASSWORD}@localhost:${ORDERFLOW_DB_PORT}/${ORDERFLOW_DB_NAME}"
code .
```

Se a senha contiver caracteres especiais, codifique-a corretamente para uso em uma URL. Prefira uma conta PostgreSQL com privilégios mínimos e somente os metadados necessários. A limitação das ferramentas MCP não substitui permissões do banco. Após configurar as variáveis, verifique o servidor em **Chat: Open Customizations > MCP Servers** ou com **MCP: List Servers** no VS Code.

## Próximos passos

O sequenciamento proposto é subir e verificar o banco, adicionar a primeira migration Flyway e um endpoint de saúde, então implementar as fatias verticais de criação, consulta e transição de pedidos. Veja o [plano do walking skeleton](docs/01-escopo-mvp.md#sequenciamento-inicial).
