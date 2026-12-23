# BuildLink

Mod NeoForge para Minecraft 1.21.1 (singleplayer) que vai conectar uma IA ao mundo aberto, via MCP, para criar e editar construções.

> Estado atual: a IA se conecta ao mundo aberto e lê versão, mods, blocos e regiões, e o navegador mostra o mundo em 3D. Editar o mundo e ver a prévia ainda não existem. Veja o [design](docs/superpowers/specs/2026-12-23-buildlink-design.md).

## Conectar a IA

1. Abra um mundo singleplayer com o mod instalado.
2. Digite `/buildlink` no chat e clique em **[Copiar comando do Claude Code]**.
3. Cole o comando em um terminal. Só é preciso fazer isso uma vez: a mesma configuração vale para todos os mundos e modpacks.
4. Com o mundo aberto, inicie o Claude Code e peça, por exemplo: "quais blocos de escada este mundo tem?".

Outros clientes MCP: use o transporte HTTP com o endereço mostrado por `/buildlink` e o cabeçalho `Authorization: Bearer <token>`. É preciso suporte à versão `2025-06-18` ou `2025-11-25` do protocolo.

A porta e o token ficam em `.buildlink/connection.json`, na sua pasta de usuário. Não compartilhe esse arquivo. Para trocar o token, apague-o, reabra o mundo, remova a conexão antiga com o comando abaixo e repita os passos 2 e 3.

```powershell
claude mcp remove --scope user buildlink
```

| Ferramenta | Função |
|---|---|
| `world_info` | Versão, mods, dimensões e posição do jogador |
| `search_blocks` | Busca blocos disponíveis, inclusive de mods, e seus estados |
| `read_region` | Lê os blocos de uma caixa do mundo, até 16.384 por vez |

## Ver o mundo em 3D

Com um mundo aberto, digite `/buildlink` no chat e clique em **[Abrir visualizador 3D]**. A página mostra a área em volta de você e se atualiza sozinha a cada 2 segundos. Os blocos aparecem com a cor e o formato aproximados, ainda sem texturas.

Arraste para girar, use a roda do mouse para aproximar e o botão direito para mover.

## Estrutura

| Pasta | Conteúdo |
|---|---|
| `src/main/java/dev/buildlink` | Código do mod |
| `src/main/resources`, `src/main/templates` | Traduções e metadados do mod |
| `web/` | Visualizador 3D no navegador (Vite, TypeScript, Three.js) |
| `docs/` | Design e decisões |

## Desenvolvimento

Requer JDK 21 e Node.js 22.

```powershell
.\gradlew.bat build
```

```powershell
.\gradlew.bat runClient
```

Para mudar o código com o jogo aberto, inicie-o assim:

```powershell
.\gradlew.bat runClient -Photswap
```

Para entrar direto em um mundo, acrescente `'-Pworld=nome da pasta do mundo'`.

Depois de cada mudança, em outro terminal:

```powershell
.\gradlew.bat hotSwap
```

Vale para mudanças dentro de métodos. Se for preciso reiniciar (campos novos, por exemplo), o comando avisa. Código que roda só ao abrir o mundo, como a lista de ferramentas, exige sair do mundo e entrar de novo.

Testes dentro do jogo, sem abrir janela:

```powershell
.\gradlew.bat runGameTestServer
```

O arquivo do mod sai em `build/libs/`.

O visualizador já é compilado junto com o mod. Para mexer só nele, com o jogo aberto, rode a partir de `web/` (`npm install` só na primeira vez):

```powershell
npm install
```

```powershell
npm run dev
```

Para a página de desenvolvimento ter acesso ao mundo, copie o link do visualizador no jogo e troque a porta `25580` pela do Vite.

## Licença

Ainda não definida (`All Rights Reserved`, padrão do template). A base veio do MDK do NeoForge, sob MIT: veja `TEMPLATE_LICENSE.txt`.
