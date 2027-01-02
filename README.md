<p align="center">
  <img src="docs/readme/header.svg" width="100%" alt="Kyrox Client. Comfort and automation for modded Minecraft. A small block house lifts its walls and shows the storage and machines inside.">
</p>

<p align="center">
  <img src="docs/readme/badge-minecraft.svg" alt="Minecraft 1.21.1">
  <img src="docs/readme/badge-loader.svg" alt="Loader: NeoForge">
  <img src="docs/readme/badge-status.svg" alt="Status: prerelease">
  <img src="docs/readme/badge-side.svg" alt="Side: client only">
</p>

Kyrox Client is a client mod for modded Minecraft. It mines while you are away, defends you, crafts from your own storage and machines, and leaves your base as it is. The server needs nothing installed.

> [!IMPORTANT]
> Made for singleplayer and for your own or private servers. Most public servers forbid functions like these.

<p align="center">
  <img src="docs/readme/base-turn.webp" width="800" alt="The 3D view of a base turns once around. Halfway the walls become transparent and the storage, cables, machines and chests inside are highlighted.">
</p>

## What it does

The newest version is 0.6.0 Prerelease 4. Its code is on the branch [`stufe-0.6-felder`](https://github.com/sxwxbxr/kyrox-client/tree/stufe-0.6-felder). Functions marked **prerelease** are only there, the branch `main` still holds 0.2.1. The pictures show 0.6.0. Textures in them belong to Mojang and the authors of the mods shown.

### Base · prerelease

Mark two corners. Kyrox finds storage, machines, chests, fields and the way out between them, and shows them in a 3D view of your real blocks. You can turn it, zoom, look through the walls and go through it floor by floor. Apart from harvesting and replanting your fields, its jobs never break or place a block inside the base and three blocks around it.

<p align="center">
  <img src="docs/readme/base.webp" width="800" alt="The page Base: the 3D view on the left, on the right a list with Refined Storage, machines, chests, field and crafting table, each with a switch.">
</p>

<p align="center">
  <img src="docs/readme/base-floors.webp" width="560" alt="The 3D view is built up floor by floor, from the ground to the roof.">
</p>

### Craft · prerelease

Choose an item and an amount. Kyrox tells you in plain sentences what it will do before you press Start. It uses what you have first: chests, Refined Storage, and the machines in your base. What is still missing it mines, harvests or hunts outside.

<p align="center">
  <img src="docs/readme/craft.webp" width="800" alt="The page Craft with the plan for an iron sword in seven steps, from looking into unopened chests to crafting in the Crafting Grid.">
</p>

### AFK Mining

Mines the ores you choose with Baritone. It fights back, eats, keeps a totem ready, walls itself in to heal, crafts new tools and leaves the world before it gets deadly. Over Discord or ntfy it can tell you how the run went.

<p align="center">
  <img src="docs/readme/discord.webp" width="480" alt="The picture of a Discord message: the collected items with icons and exact numbers, below them health, best pickaxe and inventory.">
</p>

Example with made-up numbers. The picture is new in 0.6.0 Prerelease 4.

### Combat

AutoFight weighs enemies, weapons and your health, and decides between attacking, being careful and retreating. AutoTotem knows the Curios slot too.

<p align="center">
  <img src="docs/readme/combat.webp" width="800" alt="The tab Combat with AutoTotem, AutoFight, Emergency Shelter, Killaura, Multiaura, TP Aura, Criticals and Perfect Timing.">
</p>

### Vision

Xray for the blocks you choose, at first all ores of all mods. ESP outlines chests, spawners, mobs, players and items. Fullbright makes caves as bright as day.

<p align="center">
  <img src="docs/readme/vision.webp" width="800" alt="The tab Vision with Xray, ESP and Fullbright.">
</p>

There are also functions for movement, for everyday things such as sorting, refilling and farming, and against annoyances such as knockback or blindness.

## How it works

1. **Mark your base.** Press **Insert**, open Base and set two opposite corners.
2. **Check what was found.** Switch off what Kyrox should not touch.
3. **Start a job.** Choose an item in Craft or ores in Mining. You can stop at any time.

## Install

There is no download on this page yet. Until the first release, [build the jar yourself](#build-from-source).

1. Use Minecraft 1.21.1 with NeoForge.
2. Put the Kyrox jar into the folder `mods` of your instance.
3. For AFK Mining, Mine, and jobs that walk, add the API edition of [Baritone](https://github.com/cabaletta/baritone) for NeoForge.
4. Press **Insert** in the game to open the menu.

## Versions

| Minecraft | Loader | State |
|---|---|---|
| 1.21.1 | NeoForge | In development, built for All the Mods 10 |
| 26.1.2 | NeoForge | Paused, older state |
| 1.20.1 | Forge | Paused, older state |
| 1.12.2 | Forge | Paused, older state |

How far the current prerelease (0.6.0) is tested:

| Where | State |
|---|---|
| Small test world with Refined Storage and Mekanism | Automated checks in the running game |
| Full All the Mods 10, singleplayer | Automated checks in the running game |
| Long AFK runs | Not tested with this version |
| Server with several players | Not tested yet |

Every change is listed in the game under «Release Notes» and in [kyrox-notes.txt](https://github.com/sxwxbxr/kyrox-client/blob/stufe-0.6-felder/core/src/main/resources/kyrox-notes.txt).

## Limits

- It is a prerelease. Keep a backup of your world.
- No hour of AFK mining is promised. In All the Mods 10 on Hard, earlier versions often stopped sooner, by leaving the world or walling in.
- Kyrox only knows the parts of the base that your game has loaded, and the content of a chest only once it was opened.
- Crafting from a storage network works with Refined Storage. Applied Energistics 2 only works with a carried Wireless Terminal, and Kyrox cannot order there.
- AFK Mining is not tested in the Nether and the End.

## Build from source

These steps build the newest prerelease. You need two JDKs: 25 to run Gradle and 21 to compile. This version also compiles against other mods, such as Baritone, Curios and Refined Storage. Those jars are not in this repository: put them into `libs/`. Their names, and where they come from, are in `neoforge-1.21.1/build.gradle`.

```sh
git clone -b stufe-0.6-felder https://github.com/sxwxbxr/kyrox-client.git
cd kyrox-client
sh gradlew :core:test :neoforge-1.21.1:build
```

The finished jar is then in `neoforge-1.21.1/build/libs/`.

Before your first push, run `sh tools/pre-push-install.sh` once. The hook holds back credentials, private addresses and jars of others. Private names that must not get out go line by line into `.git/info/private-words`, which stays on your PC.

## License and thanks

All rights reserved, see [LICENSE](LICENSE). The source is public to read.

- [Baritone](https://github.com/cabaletta/baritone) finds the ways and does the digging. It is a project of its own with its own license and is not included here.
- The fonts Inter, Archivo and Geist Mono are under the SIL Open Font License 1.1. The text is beside the fonts as `OFL.txt`.

Kyrox Client is not an official Minecraft product and is not approved by or associated with Mojang or Microsoft.
