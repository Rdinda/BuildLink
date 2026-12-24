# BuildLink: design

Status: **aprovado em 2026-12-23**

## Objetivo

Permitir que uma IA crie e edite construções em um mundo de Minecraft aberto, usando os blocos que aquele mundo realmente tem (inclusive os de modpacks), com prévia antes de aplicar.

## Decidido

- NeoForge, Minecraft 1.21, singleplayer.
- Conexão da IA via MCP.
- Foco só em construções.
- Interface web de gestão com visualização 3D que gira.

## Confirmado com o design

- **Versão:** 1.21.1.
- **Prévia:** a IA cria uma proposta, que aparece como blocos fantasmas no jogo e na web. Só entra no mundo após confirmação.
- **Desfazer:** toda aplicação guarda os blocos anteriores, inclusive dados de baús e similares.
- **Fora do escopo inicial:** servidores multiplayer, mobs, inventário, redstone automática e controle do jogador.

## Arquitetura

```
IA (cliente MCP) ──┐
                   ├── HTTP em 127.0.0.1 ── mod BuildLink ── mundo aberto
Navegador (web) ───┘
```

- O servidor local liga ao abrir um mundo e desliga ao fechá-lo.
- Leituras e escritas do mundo rodam na thread do servidor do jogo. Uma proposta entra de uma vez, como no `/fill`, para nunca ficar pela metade.
- Os blocos vêm do registro do jogo em execução, com seus estados (direção, metade etc.). Assim, os blocos de mods aparecem sem lista manual.

### Ferramentas da IA

| Ferramenta | Função |
|---|---|
| `world_info` | Versão, mods, dimensão e posição do jogador |
| `search_blocks` | Busca blocos disponíveis e seus estados |
| `read_region` | Lê uma região limitada |
| `propose_edit` | Cria uma proposta de construção, sem alterar o mundo |
| `proposal_status` | Informa se foi aprovada, recusada ou aplicada |

A IA não aprova a própria proposta: isso fica com o jogador.

### Histórico

Um `SavedData` do mundo (`data/buildlink_history.dat`) guarda a prévia atual, as últimas 20 construções aplicadas e as últimas 20 desfeitas, recusadas ou trocadas, até 1 milhão de blocos em cada grupo. Ele acompanha o mundo em cópias e é salvo com ele, e também logo após cada aprovação, porque o jogo grava os blocos antes do salvamento automático. Depois de uma queda, o histórico pode ainda mostrar como construída uma obra que acabou de ser desfeita; desfazê-la de novo não muda nada.

### Importação de arquivos

O jogador importa `.schem`, `.litematic`, `.nbt` e `.schematic` pela página ou pelo menu da chave. O formato é reconhecido pelo conteúdo, e o arquivo vira uma proposta comum, então prévia, ajustes, aprovação e histórico são os mesmos.

- Os blocos passam pelo conversor de versões do próprio jogo. Os arquivos antigos, com blocos por número, são remontados como chunks da 1.12 para usar a mesma conversão dos mundos antigos.
- Só entram estados de bloco. Dados de baús, placas e blocos de comando ficam de fora: exigiriam mudar propostas e histórico, e um arquivo baixado poderia trazer comandos.
- Limites: 32 MB por arquivo, 512 MB depois de descompactado e 262.144 blocos. O da IA continua em 32.768.
- Só a chave do visualizador envia arquivos; a da IA, não.

### Segurança

- Escuta apenas em `127.0.0.1`.
- Exige token e valida `Origin`, para que outros sites abertos no navegador não acessem o mundo.
- Limites de tamanho por leitura e por proposta.

## Abordagens para o MCP

1. **Camada pequena própria (escolhida):** HTTP e JSON-RPC dentro do mod. Menos dependências e menos risco de conflito em modpacks. Em troca, mantemos a parte do protocolo que usarmos. O Java oficial do Minecraft 1.21.1 inclui `jdk.httpserver`, então não há dependência extra.
2. **SDK Java oficial do MCP:** protocolo pronto, mas traz bibliotecas que podem conflitar com outros mods.
3. **Processo separado em Node.js:** isola o MCP do jogo, mas exige instalar e manter outro programa aberto.

## Modelos e texturas na web

O maior risco era mostrar os blocos de mods, que podem trocar o modelo de um bloco por código próprio. Reproduzir isso na página seria refazer cada mod, então quem monta as faces é o jogo aberto, e a página só as desenha.

- A área é copiada na thread do servidor e montada fora dela, com os modelos que o jogo carregou. Cor de bioma, sombras e formas que dependem dos vizinhos vêm prontas.
- Baús, camas, placas e outros blocos com desenho próprio são desenhados pelo jogo em um coletor, na thread de desenho. Textos, brilhos e raios ficam de fora.
- Alguns mods esvaziam o modelo e desenham as peças direto na placa de vídeo. Nesse caso vale o modelo original do bloco, parado.
- Um bloco que falha vira caixas com a textura das partículas, sem esconder o resto da área.
- A resposta é binária: um cabeçalho em JSON, as faces e uma imagem só com as texturas usadas.
- Acima de 6 milhões de vértices, cerca de 140 MB, só uma parte aparece, e a página avisa.
- Sem parte gráfica, como no servidor de testes, a resposta traz só o cabeçalho.

## Etapas

1. Conectar a IA e ler versão, mods e blocos.
2. Ler regiões e mostrá-las na web.
3. Propostas com prévia, aprovação, aplicação e desfazer.
4. Painel com histórico.
5. Modelos e texturas reais na web.
