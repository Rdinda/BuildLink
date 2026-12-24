# BuildLink

Mod NeoForge para Minecraft 1.21.1 (singleplayer) que vai conectar uma IA ao mundo aberto, via MCP, para criar e editar construções.

> Estado atual: a IA se conecta ao mundo aberto e lê versão, mods, blocos e regiões, propõe construções e só as aplica com a sua aprovação. Também importa construções prontas de arquivos. O navegador mostra o mundo e a prévia em 3D. Veja o [design](docs/superpowers/specs/2026-12-23-buildlink-design.md).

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
| `propose_edit` | Propõe uma construção de até 32.768 blocos, sem alterar o mundo |
| `proposal_status` | Informa se a proposta foi aprovada, recusada ou desfeita |

## Aprovar e desfazer construções

Quando a IA propõe algo, a prévia aparece no jogo em blocos translúcidos. O vermelho marca o que será removido. Baús, camas e outros blocos sem modelo comum aparecem como vidro branco, e a água, como vidro azul.

Clique em **[Aprovar]** ou **[Recusar]** no chat, ou use os botões do visualizador. Depois de aprovar, **[Desfazer]** traz de volta o que havia antes, inclusive o conteúdo de baús, sem mexer nos blocos que você trocou depois.

Há uma proposta por vez: uma nova substitui a anterior, que continua no histórico.

### Mover, girar e mudar o tamanho

Faça a chave do BuildLink na bancada, com 3 barras de ferro e 1 graveto:

```text
ferro    -     ferro
  -    ferro     -
  -    graveto   -
```

Ela também está no inventário criativo, na aba BuildLink (na segunda página, pelas setas acima das abas) e em Ferramentas. Com ela na mão:

- clique em uma das setas em volta da prévia para mover 1 bloco, ou 5 se estiver agachado;
- clique com o botão direito fora das setas para abrir o menu, com girar, tamanho, aprovar e recusar.

A página tem os mesmos controles, e o que muda em um lugar aparece no outro. **Ajustar** devolve uma construção aprovada à prévia.

O tamanho cresce repetindo os trechos mais lisos, sem partir portas, camas nem baús. Em telhados inclinados, aumentar no sentido da inclinação cria um degrau.

### Histórico

O histórico fica salvo com o mundo: dá para desfazer ou ajustar uma construção mesmo depois de fechar o jogo, e a prévia que estava aberta volta também. Ele aparece na página e, no jogo, no botão **Histórico** do menu da chave.

- **Desfazer** funciona em qualquer construção da lista, desde que nenhuma posterior tenha mexido nos mesmos blocos.
- **Trazer de volta** devolve à prévia algo que você desfez ou recusou, ou que a IA trocou por outra proposta.
- Ficam guardadas as últimas 20 construções aplicadas e as últimas 20 que não estão no mundo.
- Construções enormes contam mais: cada grupo guarda até 1 milhão de blocos no total.
- Se você remover um mod, as construções com blocos dele continuam na lista, mas só para consulta.

### Importar um arquivo

Na página, clique em **Importar construção** ou solte o arquivo sobre ela. No jogo, use o botão **Importar** do menu da chave, ou solte o arquivo na janela com o menu aberto. A prévia aparece na sua frente e pode ser movida, girada, redimensionada, aprovada e desfeita como as da IA.

| Extensão | De onde vem |
|---|---|
| `.schem` | WorldEdit e FAWE, versões 1 a 3 do formato |
| `.litematic` | Litematica, inclusive com várias regiões |
| `.nbt` | Bloco de estrutura do jogo e Create |
| `.schematic` | MCEdit e WorldEdit até a 1.12, com blocos por número |

- O limite é de 262.144 blocos, sem contar o ar, e 32 MB por arquivo. Perto do limite, o jogo para por 1 a 2 segundos a cada ajuste e ao aprovar.
- Blocos de versões antigas são convertidos. Os que não existem no seu jogo, por falta do mod ou por serem de uma versão mais nova, ficam de fora, e um aviso diz quais.
- Só os blocos são importados: baús chegam vazios, placas sem texto, e quadros e suportes de armadura não vêm.
- O ar do arquivo é ignorado, então o terreno que já ocupa o lugar continua lá, inclusive dentro da construção.

### Quem pode aprovar

A chave de acesso da IA não serve para aprovar. A página usa outra, que muda a cada vez que o jogo é aberto e só sai pelo link de `/buildlink`.

## Ver o mundo em 3D

Com um mundo aberto, digite `/buildlink` no chat e clique em **[Abrir visualizador 3D]**. A página mostra a área em volta de você, com seu personagem e a skin que o jogo está usando, e se atualiza sozinha a cada 2 segundos. Os blocos aparecem com os modelos e as texturas do jogo aberto, inclusive os de mods e do seu pacote de recursos.

Alguns detalhes desenhados por código próprio ainda não aparecem: o texto das placas, animações e peças que giram dentro de máquinas, como a roda da roda-d'água do Create. Blocos que a página não consegue desenhar viram caixas com a textura mais próxima. Uma mudança só no conteúdo de um bloco, como a estampa de um estandarte ou as peças de um cabo do Applied Energistics, aparece quando algum bloco da área mudar.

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
