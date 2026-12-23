# BuildLink

Mod NeoForge para Minecraft 1.21.1 (singleplayer) que vai conectar uma IA ao mundo aberto, via MCP, para criar e editar construções.

> Estado atual: estrutura inicial. A conexão com a IA, a edição do mundo e a prévia ainda não existem. Veja o [design](docs/superpowers/specs/2026-12-23-buildlink-design.md).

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

O arquivo do mod sai em `build/libs/`.

Visualizador, a partir de `web/` (`npm install` só na primeira vez):

```powershell
npm install
```

```powershell
npm run dev
```

## Licença

Ainda não definida (`All Rights Reserved`, padrão do template). A base veio do MDK do NeoForge, sob MIT: veja `TEMPLATE_LICENSE.txt`.
