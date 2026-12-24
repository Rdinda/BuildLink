# Etapa 3: propostas com prévia, aprovação e desfazer

**Objetivo:** a IA propõe uma construção, o jogador vê a prévia no jogo e na web, aprova ou recusa, e pode desfazer.

**Design:** [2026-12-23-buildlink-design.md](../specs/2026-12-23-buildlink-design.md)

## Decisões

- Uma proposta pendente por vez. Uma nova substitui a anterior, para a IA poder ajustar.
- `propose_edit` aceita `fill` (cheio, paredes ou casca), `set` (posições) e `layers` (o mesmo formato de `read_region`).
- Até 32.768 blocos, o limite do `/fill` do jogo. A aplicação ocorre de uma vez, como no `/fill`, para nunca ficar pela metade.
- Mudança no design: ele previa escrever em lotes. No tamanho máximo, o jogo para por cerca de 0,3 s.
- A IA não aprova: a página usa uma chave própria, que só sai pelo link de `/buildlink` e não é gravada em disco.
- Baús e similares substituídos têm o conteúdo guardado para o desfazer, sem derrubar itens. A prévia avisa quando isso ocorre.
- Desfazer ia da mais recente para a mais antiga; desde a etapa 4, vale para qualquer uma sem outra por cima. Não mexe em posições cujo bloco mudou depois.
- Propostas e desfazer duram enquanto o mundo estiver aberto. Desde a etapa 4, ficam salvos com o mundo.
- Ajustes do jogador (pedidos em 2026-12-23): mover, girar e redimensionar a prévia, no jogo com a chave e na página. `edit/Layout` recalcula tudo a partir do original, então os ajustes são reversíveis.

## Tarefas

- [x] `edit/EditParser`, `edit/Proposal`, `edit/Proposals`. Teste no jogo: `ProposalGameTests`.
- [x] `world/ProposeEditTool`, `world/ProposalStatusTool`, rotas da web e subcomandos de `/buildlink`.
- [x] `client/GhostRenderer`: blocos fantasmas no jogo; vermelho marca o que será removido.
- [x] `web/`: prévia, Aprovar, Recusar e Desfazer.
- [x] Conferir a prévia no jogo aberto.
- [x] Conferir no jogo aberto: aprovar e desfazer pela web, com o jogo pausado, e aprovar, recusar e desfazer pelos comandos do chat.
- [x] `edit/Layout`, item `wrench`, `client/Wrench`, `client/WrenchScreen` e controles da página, conferidos em uma cópia do mundo.
