<div align="center">

<img src="src/main/resources/buildlink.png" width="112" alt="Ícone do BuildLink: uma chave de ferro">

# BuildLink

**Sua IA constrói no Minecraft. Você vê a prévia, ajusta e decide.**

![Minecraft 1.21.1](https://img.shields.io/badge/Minecraft-1.21.1-3c8527)
![NeoForge 21.1.268+](https://img.shields.io/badge/NeoForge-21.1.268%2B-d7742f)
![Java 21](https://img.shields.io/badge/Java-21-437291)
![MCP](https://img.shields.io/badge/protocolo-MCP-59c3dd)

**Português** · [English](README.md)

[Instalar](#instalar) · [Conectar a IA](#conectar-a-ia) · [Como usar](#como-usar)

<img src="docs/images/pt-BR/visualizador-previa.jpg" alt="Página do BuildLink no navegador, com a prévia translúcida de um chalé e os controles para girar, mover, mudar o tamanho e aprovar">

</div>

<br>

BuildLink é um mod para mundos singleplayer que liga uma IA ao mundo aberto por [MCP](https://modelcontextprotocol.io). A IA consulta os blocos que existem no seu jogo, inclusive os de mods, e propõe construções. Nada muda no mundo até você aprovar.

| Prévia no jogo | Depois de aprovar |
|:---:|:---:|
| <img src="docs/images/pt-BR/previa-no-jogo.jpg" alt="Chalé em blocos translúcidos no jogo, com setas em volta para movê-lo"> | <img src="docs/images/pt-BR/construcao-aprovada.jpg" alt="O mesmo chalé construído, com telhado escuro e chaminé acesa"> |

## Recursos

- **Construção por conversa:** peça ao Claude Code, ou a outro cliente MCP, e receba uma prévia em 3D.
- **Você decide:** a IA não consegue aprovar as próprias propostas.
- **Ajustes antes e depois:** mova, gire e mude o tamanho, no jogo ou no navegador.
- **Mundo em 3D no navegador:** com os modelos e as texturas do seu jogo, mods e pacote de recursos.
- **Histórico salvo com o mundo:** desfaça ou traga de volta uma construção, mesmo depois de fechar o jogo.
- **Importação de arquivos:** `.schem`, `.litematic`, `.nbt` e `.schematic`.
- **Em português e inglês:** o mod e a página seguem o idioma escolhido no Minecraft.

## Instalar

Você precisa do Minecraft 1.21.1 com o [NeoForge](https://neoforged.net) 21.1.268 ou mais novo da linha 21.1.

Ainda não há versão pronta para baixar. Por enquanto, compile o mod com o JDK 21 e o Node.js 22 (no Linux e no macOS, use `./gradlew`):

```powershell
.\gradlew.bat build
```

Depois, copie `build/libs/buildlink-0.1.0.jar` para a pasta `mods` do jogo ou do modpack.

## Conectar a IA

1. Abra um mundo singleplayer com o mod instalado.
2. Digite `/buildlink` no chat e clique em **[Copiar comando do Claude Code]**.
3. Cole o comando em um terminal. Só é preciso fazer isso uma vez: a mesma configuração vale para todos os mundos e modpacks.
4. Com o mundo aberto, inicie o Claude Code e faça um pedido:

> Construa um chalé de madeira escura na minha frente, com chaminé e um caminho até a porta.

> [!IMPORTANT]
> O comando copiado inclui sua chave de acesso. Não o compartilhe, nem o arquivo `.buildlink/connection.json`, que fica na sua pasta de usuário.

<details>
<summary><b>Outros clientes MCP</b></summary>

Use o transporte HTTP com o endereço mostrado por `/buildlink` e o cabeçalho `Authorization: Bearer <token>`. É preciso suporte à versão `2025-06-18` ou `2025-11-25` do protocolo. A porta e o token ficam em `.buildlink/connection.json`.

</details>

<details>
<summary><b>Trocar a chave de acesso</b></summary>

Apague `.buildlink/connection.json`, reabra o mundo, remova a conexão antiga com o comando abaixo e repita os passos 2 e 3.

```powershell
claude mcp remove --scope user buildlink
```

</details>

<details>
<summary><b>Ferramentas que a IA recebe</b></summary>

| Ferramenta | Função |
|---|---|
| `world_info` | Versão, mods, dimensões e posição do jogador |
| `search_blocks` | Busca blocos disponíveis, inclusive de mods, e seus estados |
| `read_region` | Lê os blocos de uma caixa do mundo, até 16.384 por vez |
| `propose_edit` | Propõe uma construção de até 32.768 blocos, sem alterar o mundo |
| `proposal_status` | Informa se a proposta foi aprovada, recusada ou desfeita |

</details>

## Como usar

### Aprovar e desfazer

A prévia aparece no jogo em blocos translúcidos, e o vermelho marca o que será removido. Baús, camas e outros blocos sem modelo comum aparecem como vidro branco, e a água, como vidro azul.

Clique em **[Aprovar]** ou **[Recusar]** no chat, ou use os botões da página. Depois de aprovar, **[Desfazer]** traz de volta o que havia antes, inclusive o conteúdo de baús, sem mexer nos blocos que você trocou depois.

Há uma proposta por vez: uma nova substitui a anterior, que continua no histórico.

### Mover, girar e mudar o tamanho

<img src="docs/images/pt-BR/menu-da-chave.jpg" alt="Menu da chave no jogo, com botões para girar, mudar o tamanho, aprovar, recusar, importar e abrir o histórico">

Faça a chave do BuildLink na bancada, com 3 barras de ferro e 1 graveto:

<table>
<tr><td align="center">Ferro</td><td></td><td align="center">Ferro</td></tr>
<tr><td></td><td align="center">Ferro</td><td></td></tr>
<tr><td></td><td align="center">Graveto</td><td></td></tr>
</table>

Ela também está no inventário criativo, na aba BuildLink (na segunda página, pelas setas acima das abas) e em Ferramentas. Com ela na mão:

- clique em uma das setas em volta da prévia para mover 1 bloco, ou 5 se estiver agachado;
- clique com o botão direito fora das setas para abrir o menu.

A página tem os mesmos controles, e o que muda em um lugar aparece no outro. **Ajustar** devolve uma construção aprovada à prévia.

O tamanho cresce repetindo os trechos mais lisos, sem partir portas, camas nem baús. Em telhados inclinados, aumentar no sentido da inclinação cria um degrau.

### Ver o mundo em 3D

<img src="docs/images/pt-BR/visualizador-mundo.jpg" alt="Página do BuildLink mostrando o chalé construído, uma vila e o jogador, com as texturas do jogo">

Com um mundo aberto, digite `/buildlink` no chat e clique em **[Abrir visualizador 3D]**. A página mostra a área em volta de você, com seu personagem e sua skin, e se atualiza sozinha a cada 2 segundos.

Arraste para girar, use a roda do mouse para aproximar e o botão direito para mover.

Blocos de mods também aparecem. Na imagem, há blocos de Create, Mekanism, Applied Energistics 2, Sophisticated Storage, Functional Storage e Supplementaries:

<img src="docs/images/pt-BR/blocos-de-mods.jpg" alt="Máquinas, baús e outros blocos de seis mods, desenhados na página com suas texturas">

<details>
<summary><b>O que ainda não aparece na página</b></summary>

- Texto das placas, animações e peças que giram dentro de máquinas, como a roda da roda-d'água do Create.
- Blocos que a página não consegue desenhar viram caixas com a textura mais próxima.
- Uma mudança só no conteúdo de um bloco, como a estampa de um estandarte ou as peças de um cabo do Applied Energistics, aparece quando algum bloco da área mudar.

</details>

### Importar um arquivo

Na página, clique em **Importar construção** ou solte o arquivo sobre ela. No jogo, use o botão **Importar** do menu da chave, ou solte o arquivo na janela com o menu aberto. A prévia aparece na sua frente e funciona como as da IA.

| Extensão | De onde vem |
|---|---|
| `.schem` | WorldEdit e FAWE, versões 1 a 3 do formato |
| `.litematic` | Litematica, inclusive com várias regiões |
| `.nbt` | Bloco de estrutura do jogo e Create |
| `.schematic` | MCEdit e WorldEdit até a 1.12, com blocos por número |

<details>
<summary><b>Limites e detalhes da importação</b></summary>

- O limite é de 262.144 blocos, sem contar o ar, e 32 MB por arquivo. Perto do limite, o jogo para por 1 a 2 segundos a cada ajuste e ao aprovar.
- Blocos de versões antigas são convertidos. Os que não existem no seu jogo, por falta do mod ou por serem de uma versão mais nova, ficam de fora, e um aviso diz quais.
- Só os blocos são importados: baús chegam vazios, placas sem texto, e quadros e suportes de armadura não vêm.
- O ar do arquivo é ignorado, então o terreno que já ocupa o lugar continua lá, inclusive dentro da construção.

</details>

### Histórico

O histórico aparece na página e, no jogo, no botão **Histórico** do menu da chave. A prévia que estava aberta também volta quando você reabre o mundo.

- **Desfazer** funciona em qualquer construção da lista, desde que nenhuma posterior tenha mexido nos mesmos blocos.
- **Trazer de volta** devolve à prévia algo que você desfez ou recusou, ou que a IA trocou por outra proposta.

<details>
<summary><b>Quanto fica guardado</b></summary>

- Ficam guardadas as últimas 20 construções aplicadas e as últimas 20 que não estão no mundo.
- Construções enormes contam mais: cada grupo guarda até 1 milhão de blocos no total.
- Se você remover um mod, as construções com blocos dele continuam na lista, mas só para consulta.

</details>

## Segurança

- O mod só aceita conexões do seu próprio computador (`127.0.0.1`).
- A chave de acesso da IA não serve para aprovar nem para enviar arquivos. A página usa outra, que muda a cada vez que o jogo é aberto e só sai pelo link de `/buildlink`.

## Licença

O BuildLink é distribuído sob a [licença MIT](LICENSE). A base veio do MDK do NeoForge, também sob MIT: veja [`TEMPLATE_LICENSE.txt`](TEMPLATE_LICENSE.txt).

BuildLink não é um produto oficial do Minecraft e não tem ligação com a Mojang nem com a Microsoft.
