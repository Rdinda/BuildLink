<div align="center">

<img src="src/main/resources/buildlink.png" width="112" alt="BuildLink icon: an iron wrench">

# BuildLink

**Your AI builds in Minecraft. You preview, adjust and decide.**

![Minecraft 1.21.1](https://img.shields.io/badge/Minecraft-1.21.1-3c8527)
![NeoForge 21.1.268+](https://img.shields.io/badge/NeoForge-21.1.268%2B-d7742f)
![Java 21](https://img.shields.io/badge/Java-21-437291)
![MCP](https://img.shields.io/badge/protocol-MCP-59c3dd)

**English** · [Português](README.pt-BR.md)

[Install](#install) · [Connect your AI](#connect-your-ai) · [Usage](#usage)

<img src="docs/images/viewer-preview.jpg" alt="The BuildLink page in a browser, with a translucent preview of a cottage and controls to rotate, move, resize and approve it">

</div>

<br>

BuildLink is a mod for singleplayer worlds that connects an AI to the world you have open, through [MCP](https://modelcontextprotocol.io). The AI looks up the blocks that exist in your game, including modded ones, and proposes builds. Nothing changes in the world until you approve.

| In-game preview | After approval |
|:---:|:---:|
| <img src="docs/images/in-game-preview.jpg" alt="A cottage made of translucent blocks in the game, with arrows around it to move it"> | <img src="docs/images/approved-build.jpg" alt="The same cottage built, with a dark roof and a lit chimney"> |

## Features

- **Build by chatting:** ask Claude Code, or another MCP client, and get a 3D preview.
- **You decide:** the AI cannot approve its own proposals.
- **Adjust before and after:** move, rotate and resize, in the game or in the browser.
- **Your world in 3D in the browser:** with the models and textures of your game, mods and resource pack.
- **History saved with the world:** undo a build or bring it back, even after closing the game.
- **File import:** `.schem`, `.litematic`, `.nbt` and `.schematic`.
- **English and Portuguese:** the mod and the page follow the language you chose in Minecraft.

## Install

You need Minecraft 1.21.1 with [NeoForge](https://neoforged.net) 21.1.268 or newer in the 21.1 line.

There is no ready-made download yet. For now, build the mod with JDK 21 and Node.js 22 (on Linux and macOS, use `./gradlew`):

```powershell
.\gradlew.bat build
```

Then copy `build/libs/buildlink-0.1.0.jar` to the `mods` folder of your game or modpack.

## Connect your AI

1. Open a singleplayer world with the mod installed.
2. Type `/buildlink` in the chat and click **[Copy Claude Code command]**.
3. Paste the command into a terminal. You only need to do this once: the same setup works for every world and modpack.
4. With the world open, start Claude Code and ask for something:

> Build a dark wood cottage in front of me, with a chimney and a path to the door.

> [!IMPORTANT]
> The copied command includes your access key. Do not share it, or the `.buildlink/connection.json` file in your user folder.

<details>
<summary><b>Other MCP clients</b></summary>

Use the HTTP transport with the address shown by `/buildlink` and the header `Authorization: Bearer <token>`. The client must support version `2025-06-18` or `2025-11-25` of the protocol. The port and token are in `.buildlink/connection.json`.

</details>

<details>
<summary><b>Change the access key</b></summary>

Delete `.buildlink/connection.json`, reopen the world, remove the old connection with the command below and repeat steps 2 and 3.

```powershell
claude mcp remove --scope user buildlink
```

</details>

<details>
<summary><b>Tools the AI gets</b></summary>

| Tool | Purpose |
|---|---|
| `world_info` | Version, mods, dimensions and player position |
| `search_blocks` | Searches the available blocks, including modded ones, and their states |
| `read_region` | Reads the blocks in a box of the world, up to 16,384 at a time |
| `propose_edit` | Proposes a build of up to 32,768 blocks, without changing the world |
| `proposal_status` | Tells whether a proposal was approved, rejected or undone |

</details>

## Usage

### Approve and undo

The preview shows up in the game as translucent blocks, with red marking what will be removed. Chests, beds and other blocks without a regular model appear as white glass, and water as blue glass.

Click **[Approve]** or **[Reject]** in the chat, or use the buttons on the page. After you approve, **[Undo]** restores what was there before, including the contents of chests, without touching blocks you changed afterwards.

There is one proposal at a time: a new one replaces the previous one, which stays in the history.

### Move, rotate and resize

<img src="docs/images/wrench-menu.jpg" alt="The wrench menu in the game, with buttons to rotate, resize, approve, reject, import and open the history">

Craft the BuildLink Wrench at a crafting table, with 3 iron ingots and 1 stick:

<table>
<tr><td align="center">Iron</td><td></td><td align="center">Iron</td></tr>
<tr><td></td><td align="center">Iron</td><td></td></tr>
<tr><td></td><td align="center">Stick</td><td></td></tr>
</table>

It is also in the creative inventory, in the BuildLink tab (on the second page, through the arrows above the tabs) and under Tools & Utilities. While holding it:

- click one of the arrows around the preview to move it 1 block, or 5 while sneaking;
- right-click away from the arrows to open the menu.

The page has the same controls, and a change in one place shows up in the other. **Adjust** turns an approved build back into a preview.

Builds grow by repeating their plainest sections, without splitting doors, beds or chests. On sloped roofs, growing along the slope creates a step.

### See the world in 3D

<img src="docs/images/viewer-world.jpg" alt="The BuildLink page showing the finished cottage, a village and the player, with the game's textures">

With a world open, type `/buildlink` in the chat and click **[Open 3D viewer]**. The page shows the area around you, with your character and skin, and updates on its own every 2 seconds.

Drag to rotate, scroll to zoom and use the right mouse button to pan.

Modded blocks show up too. This image has blocks from Create, Mekanism, Applied Energistics 2, Sophisticated Storage, Functional Storage and Supplementaries:

<img src="docs/images/modded-blocks.jpg" alt="Machines, chests and other blocks from six mods, drawn on the page with their textures">

<details>
<summary><b>What the page does not show yet</b></summary>

- Text on signs, animations and parts that spin inside machines, such as the wheel of Create's water wheel.
- Blocks the page cannot draw become boxes with the closest texture.
- A change only to the contents of a block, such as the pattern on a banner or the parts on an Applied Energistics cable, shows up when some block in the area changes.

</details>

### Import a file

On the page, click **Import build** or drop the file onto it. In the game, use the **Import** button in the wrench menu, or drop the file onto the window with the menu open. The preview appears in front of you and works like the ones from the AI.

| Extension | Where it comes from |
|---|---|
| `.schem` | WorldEdit and FAWE, versions 1 to 3 of the format |
| `.litematic` | Litematica, including files with several regions |
| `.nbt` | The game's structure block and Create |
| `.schematic` | MCEdit and WorldEdit up to 1.12, with numeric block IDs |

<details>
<summary><b>Import limits and details</b></summary>

- The limit is 262,144 blocks, not counting air, and 32 MB per file. Near the limit, the game freezes for 1 to 2 seconds on each adjustment and on approval.
- Blocks from old versions are converted. Those that do not exist in your game, because a mod is missing or they come from a newer version, are left out, and a message says which.
- Only blocks are imported: chests arrive empty, signs without text, and paintings, item frames and armor stands are not included.
- Air in the file is ignored, so any terrain already in the way stays there, even inside the build.

</details>

### History

The history is on the page and, in the game, behind the **History** button in the wrench menu. A preview that was open also comes back when you reopen the world.

- **Undo** works on any build in the list, as long as no later one changed the same blocks.
- **Bring back** returns to preview something you undid or rejected, or that the AI replaced with another proposal.

<details>
<summary><b>How much is kept</b></summary>

- The last 20 applied builds and the last 20 that are not in the world.
- Huge builds count for more: each group keeps up to 1 million blocks in total.
- If you remove a mod, builds with its blocks stay in the list, but only for reference.

</details>

## Security

- The mod only accepts connections from your own computer (`127.0.0.1`).
- The AI's access key cannot approve proposals or upload files. The page uses a different one, which changes every time the game starts and is only handed out through the `/buildlink` link.

## License

BuildLink is available under the [MIT License](LICENSE). The project started from the NeoForge MDK, also under MIT: see [`TEMPLATE_LICENSE.txt`](TEMPLATE_LICENSE.txt).

BuildLink is not an official Minecraft product and is not affiliated with Mojang or Microsoft.
