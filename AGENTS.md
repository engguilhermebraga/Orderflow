# Instruções para agentes

## Idioma e comunicação

- Responda e escreva a documentação em Português do Brasil.
- Preserve nomes técnicos e identificadores do código quando necessário.
- Explique decisões e limitações relevantes sem afirmar como decidido o que ainda estiver pendente.

## Arquitetura

- Mantenha o domínio e as regras de negócio independentes de frameworks e integrações.
- Use Controllers e DTOs para adaptar o protocolo HTTP; Controllers não contêm regras de negócio nem acessam persistência diretamente.
- Use Services/casos de uso para orquestrar operações e aplicar regras; mantenha a máquina de estados do pedido explícita no domínio.
- Use Repositories/ports para persistência. Implemente integrações externas por adapters, sem acoplar o núcleo a um fornecedor.
- Registre cada transição de estado no histórico de eventos na mesma transação da alteração do pedido.
- Isole os contratos HTTP dos modelos de domínio e persistência.

## Segurança e configuração

- Não inclua segredos, credenciais ou dados pessoais reais no código, nos testes, na documentação ou em arquivos versionados.
- Leia configuração sensível de variáveis de ambiente; forneça apenas nomes e valores fictícios em exemplos.
- Valide entradas na borda da aplicação e aplique autorização e isolamento de organização antes de expor dados.
- Use privilégios mínimos para aplicações, ferramentas MCP e bancos de dados; não trate restrições do agente como substitutas de permissões no banco.
- Não altere arquivos ou configurações do Claude Code, incluindo `~/.claude`, `~/.claude.json` e `.claude/`.

## Qualidade e entrega

- Adicione ou atualize testes automatizados para mudanças de comportamento e mantenha os testes relevantes passando.
- Não declare validações como executadas sem evidência; informe claramente qualquer bloqueio.
- Antes de concluir, revise `git diff` e `git status` para confirmar que somente mudanças relacionadas à tarefa estão incluídas.
- Preserve alterações preexistentes e evite mudanças fora do escopo solicitado.
