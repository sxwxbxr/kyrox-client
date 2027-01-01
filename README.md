# Kyrox Client

A client mod for Minecraft with comfort and automation: help in fights, AFK mining with Baritone, tool supply, an emergency shelter and more.
It belongs only in the client, the server needs nothing.

**Meant for singleplayer and your own servers.** On servers of others such functions are mostly against the rules.

## Versions

| Minecraft | Loader | State |
|---|---|---|
| 1.21.1 | NeoForge | in development, checked in All the Mods 10 |
| 26.1.2 | NeoForge | paused, older state |
| 1.20.1 | Forge | paused, older state |
| 1.12.2 | Forge | paused, older state |

What is new is told in the game under «Release Notes» and in [kyrox-notes.txt](core/src/main/resources/kyrox-notes.txt).

## Install

Put the jar into the folder `mods` of your instance. In the game **Insert** opens the menu.

AFK Mining, Mine and everything around the base also need [Baritone](https://github.com/cabaletta/baritone) in the API edition for NeoForge.
Baritone is a project of its own with its own license and is not included here.

## Build

Gradle needs a JDK 25. Some versions compile against mods of others (Baritone, Curios, Refined Storage and more).
Those jars are not in the repository, they belong in `libs/`; the file names are in the `build.gradle` of each version.

    ./gradlew :core:test :neoforge-1.21.1:build

The finished file is then in `neoforge-1.21.1/build/libs/`.

Run `sh tools/pre-push-install.sh` once before the first push. The hook holds back credentials, private addresses and jars of others.
Private names that must not get out are listed line by line in `.git/info/private-words`; that file stays on your PC.

## License

All rights reserved, see [LICENSE](LICENSE). The fonts Inter, Archivo and Geist Mono are under the SIL Open Font License 1.1,
the text is beside the fonts as `OFL.txt`.
