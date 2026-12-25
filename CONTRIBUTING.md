# Contributing to BuildLink

Thank you for helping! Issues and pull requests are welcome in English or Portuguese.

## Report a bug or suggest an idea

[Open an issue](https://github.com/Rdinda/BuildLink/issues/new/choose) and pick a template. For bigger changes, open an issue before writing code, so we can agree on the idea first.

> [!IMPORTANT]
> Never post your `.buildlink/connection.json` file, the command copied from `/buildlink` or the link to the 3D viewer. They give access to your game.

## What fits the project

BuildLink connects an AI to a singleplayer world to create and edit builds. These rules do not change:

- Nothing changes in the world until the player approves.
- The AI's access key cannot approve, reject or undo proposals, or upload files.
- Every applied change can be undone.
- The mod only accepts connections from the player's own computer.

## Set up the project

You need Git, [JDK 21](https://adoptium.net/temurin/releases/?version=21) and [Node.js 22](https://nodejs.org). On Windows, use `.\gradlew` instead of `./gradlew`.

| Command | What it does |
|---|---|
| `./gradlew build` | Builds the mod and the 3D viewer, and runs the unit tests. The `.jar` goes to `build/libs` |
| `./gradlew runGameTestServer` | Runs the tests inside the game, without opening a window |
| `./gradlew runClient` | Opens the game with the mod |

The first run downloads Minecraft and NeoForge, so it takes longer. Close other games that have BuildLink before `runClient`, because they use the same port.

<details>
<summary><b>Work on the 3D viewer with live reload</b></summary>

1. Open a world with `./gradlew runClient`.
2. In another terminal, run `npm ci` and then `npm run dev` inside the `web` folder.
3. Type `/buildlink` in the game, click **[Open 3D viewer]** and choose to copy the link instead of opening it, because its code works only once and expires in 5 minutes.
4. Open the link with `127.0.0.1:25580` replaced by the address shown by `npm run dev`.

</details>

## Where things are

| Folder | Contents |
|---|---|
| `src/main/java/dev/buildlink/edit` | Proposals, history, moving and resizing |
| `src/main/java/dev/buildlink/mcp` and `world` | The MCP protocol and the tools the AI gets |
| `src/main/java/dev/buildlink/http` | Local server and access keys |
| `src/main/java/dev/buildlink/schematic` | File import |
| `src/main/java/dev/buildlink/client` | In-game preview, wrench and screens |
| `src/main/java/dev/buildlink/gametest` | Tests that run inside the game |
| `src/test` | Unit tests |
| `web` | The 3D viewer |

## Send a pull request

1. Fork the repository and create a branch from `main`.
2. Keep each pull request about one thing.
3. Add or update tests when behavior changes. Tests that need a world go in `gametest`.
4. Run `./gradlew build runGameTestServer`.
5. Update every text in both languages: `en_us.json` and `pt_br.json` in the mod, `web/src/text.ts` on the page, and `README.md` and `README.pt-BR.md`.
6. Add screenshots when something changes on the screen.

Leave `mod_version` as it is: the release workflow updates it.

GitHub builds every pull request. If it is your first one, the build waits for a maintainer to allow it. A maintainer reviews and merges.

By contributing, you agree that your work is available under the [MIT License](LICENSE).
