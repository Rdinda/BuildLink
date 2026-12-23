# Etapa 2: ler regiões e mostrá-las na web

**Objetivo:** ver no navegador, em 3D e ao vivo, a região em volta do jogador. A IA também passa a ler regiões.

**Design:** [2026-12-23-buildlink-design.md](../specs/2026-12-23-buildlink-design.md)

## Decisões

- O mod serve a página em `http://127.0.0.1:25580/`. `/buildlink` abre o visualizador com um código de uso único, válido por 5 minutos e trocado pelo token; o token não aparece no endereço.
- Só áreas já carregadas são lidas. Ler nunca gera nem carrega terreno.
- Cada bloco aparece na cor de mapa do jogo e no seu formato real (escadas, lajes, cercas), sem texturas. Isso vale também para mods.
- A página consulta o mundo a cada 2 s e só recebe os blocos quando algo mudou.
- `read_region`: até 64 blocos por lado e 16.384 no total. Devolve camadas de texto, de baixo para cima, com legenda.

## Tarefas

- [x] `world/Region`: leitura comum à IA e à web. Teste no jogo.
- [x] `world/ReadRegionTool` e `world/ViewerApi`. Teste no jogo, por HTTP.
- [x] `http/LocalServer`, `http/Tickets`: `/mcp`, `/api/*` e a página. Teste: `LocalServerTest`.
- [x] `web/`: malha, consulta periódica, centralizar no jogador, tamanho da área.
- [x] Conferir no jogo aberto.
- [ ] Conferir com o jogo pausado e pelo link do `/buildlink`.
