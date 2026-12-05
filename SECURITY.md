# SECURITY — Política e gate pré-deploy

## Estado

O repositório implementa APIs de pedidos/disponibilidade, principal confiável, autorização de membership/tenant nos casos atuais e persistência de negócio. IdP/token de produção, RLS, cookies, upload, rate limit e integração financeira não estão configurados. Os controles abaixo que não foram implementados seguem `[Planejado]`; o Compose é para desenvolvimento local e não deve ser promovido diretamente a produção.

A proteção contra inclusão acidental de `.env` e variantes locais está em `.gitignore`; `.env.example` permanece versionável e contém apenas valores fictícios. Antes de usar qualquer credencial real, audite também o histórico Git: ignorar o arquivo agora não remove segredos de commits anteriores.

## Classificação de dados

| Classe | Exemplos possíveis | Tratamento proposto |
| --- | --- | --- |
| Pública | Marca, descrições públicas do catálogo | Publicar somente após aprovação do tenant. |
| Interna | IDs internos, estados e métricas operacionais | Acesso por função; não revelar IDs/infra em erros desnecessariamente. |
| PII | Nome, email, endereço, referência do comprador | Minimização, finalidade, controle de acesso, retenção/expurgo e proteção em trânsito/repouso conforme requisito legal. Não coletar sem necessidade. |
| Financeira sensível | Valores, instruções e referências do provedor, estado de pagamento | Acesso restrito, auditoria, minimização de logs e idempotência. Não armazenar dados de cartão; usar tokenização do provedor. |
| Segredo | Senhas, chaves API, signing secrets, DSN com credenciais | Secret manager/variáveis injetadas, rotação e nunca Git/log/resposta. |

## Modelo de ameaças resumido

Ativos: pedidos, identidade e vínculo tenant, configuração/política, eventos de auditoria, estado/referências financeiras e segredos de integração. Atores: comprador, vendedor, operador, administrador, atacante externo, operador interno, serviço/provedor comprometido.

Riscos principais: IDOR/cross-tenant, elevação de privilégio, mass assignment, fraude de preço/estado, replay/double-spend por retry/webhook, credencial vazada, SQL injection, abuso/DoS/bots, exposição de PII ou stack trace, configuração white-label usada como bypass de autorização, comprometimento do banco e alteração de trilha.

## Controles obrigatórios e situação

| Controle exigido | Situação observada / requisito |
| --- | --- |
| Segredos fora do Git | `.mcp.json` referencia `ORDERFLOW_MCP_DSN` sem valor, e `.env.example` usa valores fictícios. `.env` e variantes locais são ignorados pelo `.gitignore`; auditar o histórico antes de armazenar credenciais reais. |
| Privilégio mínimo no banco | Não há roles de aplicação/migration. `[Planejado]` Separar runtime, migração, operador e MCP; remover privilégios desnecessários. |
| Isolamento de tenant e RLS | Não existem tenants/schema/policies. `[Planejado]` Autorização em cada operação e avaliar PostgreSQL RLS como defesa adicional com contexto confiável. |
| Hash forte de senhas | Não há autenticação local. `[Planejado]` Preferir IdP; se senhas forem necessárias, usar hash moderno adaptativo (Argon2id ou alternativa aprovada), salt e parâmetros atualizados. Nunca criptografia reversível ou texto puro. |
| Cookies `HttpOnly`, `Secure`, `SameSite` | Não há sessão/cookie. `[Planejado]` Aplicar flags e expiração adequadas se autenticação por cookie for escolhida; CSRF quando aplicável. |
| Validação rigorosa na borda | Bean Validation está no POM, mas não há endpoints/DTOs. `[Planejado]` Validar estrutura, tamanho, enum, formato, limites e autorização; rejeitar campos desconhecidos/sensíveis conforme contrato. |
| Bloqueio de Mass Assignment | Não há binding de API. `[Planejado]` DTOs allowlist por operação; campos de estado, tenant, ator, totais e versão nunca são aceitos como autoridade do cliente. |
| Queries parametrizadas | Não há consultas de aplicação. `[Planejado]` Usar parâmetros JPA/SQL; revisão de queries nativas e testes de injeção. |
| Restrição de uploads | Upload não existe. `[Planejado]` Desabilitado por padrão; qualquer feature futura requer limites, validação MIME/conteúdo, antivírus quando cabível e storage isolado. |
| “Trim” de respostas | Não há respostas HTTP de negócio. `[Planejado]` DTOs de saída com allowlist, somente campos mínimos; nunca serializar entidades nem detalhes internos/PII desnecessária. |
| Ocultação de stack traces | Não há handler HTTP. `[Planejado]` Envelope sanitizado; rastros somente em logs de acesso restrito com `traceId`. |
| Rate Limit | Não implementado. `[Planejado]` Limites por identidade/IP/tenant/operação, com proteção reforçada em login, webhooks e comandos financeiros. |
| Proteção contra bots | Não implementada. `[Planejado]` WAF/bot management e controles adaptativos conforme exposição pública; CAPTCHA não substitui rate limit/autorização. |
| HTTPS forçado | Não há listener HTTP de aplicação configurado. `[Planejado]` TLS no edge, redirect/redirect policy segura, HSTS após validar domínio e proxies confiáveis configurados. |
| Security Headers | Não implementados. `[Planejado]` Definir CSP, `X-Content-Type-Options`, política de framing/referrer e headers adequados ao frontend. |
| Scan de dependências | POM declara dependências, mas não há workflow/ scanner configurado no repositório. `[Planejado]` Automatizar SCA em PR e release, corrigir findings priorizados e controlar exceções com prazo. |

Também são requisitos: log seguro, proteção contra brute force, CORS restrito, proteção de webhook (assinatura, timestamp e replay), criptografia em trânsito/repouso conforme classificação, backups protegidos, auditoria append-only e revisão de acesso.

## Gate obrigatório antes do deploy

- [ ] Threat model e classificação de dados revisados; requisitos de privacidade/retention definidos.
- [ ] OIDC/sessão, papéis e tenant isolation testados; casos IDOR positivos e negativos passam.
- [ ] RLS ativada e testada com role runtime, se adotada; credenciais runtime não são proprietárias de tabelas.
- [ ] Segredos em secret manager, com rotação; nenhum segredo em código, docs, logs, histórico Git ou imagem.
- [ ] HTTPS, cookies seguros (se usados), security headers, CORS e proteção CSRF (se aplicável) verificados.
- [ ] Validação de DTO, mass assignment, SQL injection, rate limit, abuso/bots e sanitização de respostas testados.
- [ ] Webhooks autenticados e idempotentes; funding/release/refund reconciliáveis e sem dupla execução.
- [ ] Scan de dependências/SAST/DAST definido e findings críticos/altos tratados ou formalmente aceitos.
- [ ] Backups e restauração testados; migrations, rollback operacional e monitoramento aprovados.
- [ ] Resposta a incidentes, contatos, responsabilidades e comunicação aprovados.
- [ ] Custódia real aprovada por jurídico/compliance e operação; sem essa aprovação, não movimentar fundos.

## Resposta a incidentes e revogação

1. Detectar, registrar horário/escopo e designar responsável; preservar evidências sem espalhar dados sensíveis.
2. Conter: desabilitar credencial/integração, limitar tráfego ou suspender comando financeiro; preservar acesso de auditoria.
3. Revogar/rotacionar chaves, tokens, senhas e signing secrets afetados; invalidar sessões quando aplicável. Verificar uso indevido e não apenas trocar arquivo.
4. Se envolver provedor, pausar ações financeiras automáticas e reconciliar transações pendentes antes de retomar.
5. Avaliar dados/tenants afetados, obrigações de notificação e prazos com jurídico/compliance.
6. Recuperar de versão/configuração conhecida, validar integridade e monitorar; registrar causa raiz, ações e prevenção.

Contatos, tempos de resposta, critérios de severidade e obrigações regulatórias ainda não foram definidos.
