# Etapa 1: conexão MCP

**Objetivo:** uma IA se conecta ao mundo aberto e lê versão, mods e blocos.

**Design:** [2026-12-23-buildlink-design.md](../specs/2026-12-23-buildlink-design.md)

## Decisões

- HTTP com `jdk.httpserver` e JSON com o Gson do jogo; nenhuma dependência nova.
- MCP Streamable HTTP, sem sessão e com respostas JSON. Versões `2025-06-18` e `2025-11-25`. Outras recebem `400`, o que faz clientes de duas gerações recuarem para `initialize`.
- Endereço fixo `http://127.0.0.1:25580/mcp`. Porta e token ficam em `~/.buildlink/connection.json`: uma configuração serve a todos os modpacks, e o token não vai junto quando um deles é exportado.
- Liga em `ServerStartedEvent` e desliga em `ServerStoppingEvent`; nunca liga em servidor dedicado.
- Toda leitura do mundo roda na thread do servidor, com limite de 10 s.
- `/buildlink` copia o comando de conexão. O token não aparece no chat.

## Tarefas

- [x] `mcp/McpProtocol`: `initialize`, `ping`, `tools/list`, `tools/call`, notificações e erros JSON-RPC. Teste: `McpProtocolTest`.
- [x] `mcp/McpHttpServer`: `403` para `Origin` estranho, `401` sem token, `405` fora de POST, `413` acima de 1 MiB, `202` para notificações. Teste: `McpHttpServerTest`.
- [x] `ConnectionSettings`: cria uma vez, reutiliza depois, recusa arquivo inválido sem sobrescrever. Teste: `ConnectionSettingsTest`.
- [x] `world/WorldInfoTool`, `world/SearchBlocksTool`, `BuildLinkServer`, `BuildLinkCommand`. Teste no jogo: `ConnectionGameTests`, por HTTP.
- [x] Conferir com o cliente MCP oficial e documentar a conexão no README.

## Casos que costumam falhar

- Porta ocupada por outra instância: o mundo abre normalmente e `/buildlink` avisa.
- Jogo pausado: as leituras continuam respondendo.
- Fechar o mundo com uma chamada em andamento: não trava o jogo.
- Reabrir um mundo: mesma porta e mesmo token.
