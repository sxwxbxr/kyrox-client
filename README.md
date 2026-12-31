# Kyrox Client

Client-Mod für Minecraft mit Komfort- und Automatik-Funktionen: Kampfhilfe, AFK-Mining mit Baritone, Werkzeug-Nachschub, Notbunker und mehr.
Sie gehört nur in den Client, der Server braucht nichts.

**Nur für Einzelspieler und eigene Server gedacht.** Auf fremden Servern verstossen solche Funktionen meist gegen die Regeln.

## Versionen

| Minecraft | Loader | Stand |
|---|---|---|
| 1.21.1 | NeoForge | wird entwickelt und in All the Mods 10 geprüft |
| 26.1.2 | NeoForge | pausiert, älterer Stand |
| 1.20.1 | Forge | pausiert, älterer Stand |
| 1.12.2 | Forge | pausiert, älterer Stand |

Was neu ist, steht im Spiel unter «Versionshinweise» und in [kyrox-notes.txt](core/src/main/resources/kyrox-notes.txt).

## Installieren

Die Jar-Datei in den Ordner `mods` der Instanz legen. Im Spiel öffnet **Einfg** das Menü.

Für AFK-Mining, Abbauen und Heimkehren braucht es zusätzlich [Baritone](https://github.com/cabaletta/baritone) in der API-Ausgabe für NeoForge.
Baritone ist ein eigenes Projekt mit eigener Lizenz und liegt hier nicht bei.

## Bauen

Es braucht ein JDK 25 für Gradle. Einige Versionen übersetzen gegen fremde Mods (Baritone, Curios, Refined Storage und andere).
Diese Jars liegen nicht im Repository, sie gehören nach `libs/`; die Dateinamen stehen in der `build.gradle` der jeweiligen Version.

    ./gradlew :core:test :neoforge-1.21.1:build

Die fertige Datei liegt danach in `neoforge-1.21.1/build/libs/`.

Vor dem ersten Push einmal `sh tools/pre-push-install.sh` ausführen. Der Hook hält Zugangsdaten, private Adressen und fremde Jars zurück.
Private Namen, die nicht hinausdürfen, stehen zeilenweise in `.git/info/private-words`; diese Datei bleibt auf deinem PC.

## Lizenz

Alle Rechte vorbehalten, siehe [LICENSE](LICENSE). Die Schriften Inter, Archivo und Geist Mono stehen unter der SIL Open Font License 1.1,
der Text liegt als `OFL.txt` neben den Schriften.
