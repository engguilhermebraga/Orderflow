# Instruções para o Copilot

- Responda, documente e escreva mensagens de commit em pt-BR; mantenha código, identificadores, rotas, tabelas e DTOs em inglês.
- Consulte `SPEC.md`, `ARCHITECTURE.md`, `DATA_MODEL.md`, `API.md` e `SECURITY.md` antes de implementar. Marque requisitos não implementados como `[Planejado]`; não documente propostas como fatos.
- Preserve domínio independente de Spring/HTTP/JPA. Controllers usam DTOs allowlist e não acessam persistência diretamente; casos de uso orquestram; domínio valida estados; ports/adapters isolam infraestrutura.
- Implemente por fatias verticais pequenas, incluindo contrato, regra, persistência, autorização/tenant e testes relevantes.
- Não altere migrations aplicadas em ambientes compartilhados: crie migration nova, versionada e revisada. Hoje não há migrations.
- Não hardcode configurações, credenciais, tenant, provedor ou segredos. Não confie em `tenantId` vindo do cliente.
- Não exponha entidades JPA na API nem aceite campos de estado, ator, tenant ou totais como autoridade do cliente.
- Com PostgreSQL local ativo e variáveis de `.env.example` exportadas, execute `./mvnw test`. Configure a conexão com `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` e `SPRING_DATASOURCE_PASSWORD`; o teste de contexto depende de PostgreSQL.
- Para subir o banco: `docker compose --env-file .env.example -f compose.yml up -d`. O Compose atual sobe somente PostgreSQL.
- Arquivos `.env` e variantes locais são ignorados pelo `.gitignore`; mantenha segredos fora do Git e use somente valores fictícios em `.env.example`.
