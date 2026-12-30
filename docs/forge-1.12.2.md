# Kyrox Client für Forge 1.12.2 (RLCraft Dregora)

## Befunde

- RLCraft Dregora v1.1.2b (CurseForge-Projekt 1003933, Datei 7285701): Minecraft 1.12.2,
  Forge 14.23.5.2860, empfohlen 6400 MB. Gelesen aus `manifest.json`, `modlist.html` und Configs
  des Pack-Zips. Geprüft an einer Kopie der Prism-Instanz ohne Mod Director und `itlt` (beide öffnen eigene Fenster).
- Regeln des Packs, die Funktionen betreffen: Gegenstände hebt man nur geduckt oder per Rechtsklick auf
  (ItemPhysic `customPickup`), AutoFarm und Baritone sammeln deshalb nichts von selbst ein. Waffen, Schilde und
  Rüstung sind hinter Skill-Stufen gesperrt (Reskillable). Die Testkopie hebt normal auf und bekommt Stufe 32.
- `core/` läuft unverändert auf Java 8: JvmDowngrader 2.0.1 wandelt beim Bauen um, die nötigen
  Ersatzklassen liegen im Jar. Die Tests von core laufen auf Temurin 8u514 gegen diese Umwandlung.
- Build: RetroFuturaGradle 2.0.10 mit dem Gradle-Wrapper des Repos. Kompiliert gegen Forge
  14.23.5.2847 (fest in RFG), das Pack hat 2860.
- **Baritone in RLCraft braucht eine geänderte Zeile:** in `config/normalasm.cfg` muss
  `B:optimizeFMLRemapper=false` stehen (das Pack liefert `true`). Sonst bricht Baritone an
  `BetterBlockPos` ab, weil der schnelle Remapper dessen geerbte Felder nicht umbenennt. Mit der Zeile läuft
  `baritone-api-forge-1.2.19.jar` neben FermiumBooter, im Spiel geprüft. Das Jar liegt dem Pack nicht bei.
- Der Kyrox Client selbst braucht kein Mixin.

## Unbeaufsichtigtes Abbauen: in RLCraft nicht verantwortbar

Die Funktion ist da und vorsichtiger eingestellt, verlassen darf man sich nicht auf sie:

- First Aid: Kopf oder Rumpf auf null ist der Tod, auch bei vollem Gesamtleben. Keine natürliche Heilung.
- Der Client erfährt in 1.12.2 nicht, was ihn verletzt hat.
- Mobs brauchen für Nahkampf keine Sichtlinie. Breite Mobs (Spinnen) schlagen durch eine Wand,
  der Notbunker ist gegen sie keine Deckung. Er gilt dann nicht als geschlossen und schlägt zurück.
- Sehr starke Mobs aus Mods, deren Angriffe nicht berücksichtigt sind.
- Abgebautes bleibt liegen, siehe Aufheben oben.

## Unterschiede zur Vorlage

| Funktion | Stand in 1.12.2 |
|---|---|
| AutoTotem | nur Nebenhand. Kein Baubles-Platz: das Pack hat keinen Totem-Bauble, Vanilla prüft nur die Hände |
| AntiBlind | nur Blindheit, Dunkelheit gibt es nicht |
| ESP | keine Truhenboote, Lootr-Truhen und Trial-Spawner |
| Xray | Erzwörterbuch (`#ore`, `#oreIron`) statt Block-Tags |
| Mülliste | `id:meta` |
| Armbrust | gibt es nicht |
| AutoSteal | nur Truhen und Shulkerkisten |
| Reichweite | fest 3, die längeren Waffen von RLCombat und Spartan Weaponry bleiben ungenutzt |
| Schaden lernen | nur bei genau einem Gegner in 4 Blöcken, sonst Schätzung |
| Fernkämpfer aus Mods | gelten als zielend, sobald sie den Spieler ansehen |
| Fullbright | Gamma 100 |
| AFK-Abbau | Schwelle zum Verlassen 10, ohne Totem Start verweigert (`ohnetotem`), Abbruch bei Durst 6 oder Frieren/Brennen, lebenswichtige First-Aid-Teile begrenzen das gerechnete Leben |
| Selbsttest | ohne Teil `curios` und ohne Testserver, nur Einzelspieler |
| Werkzeug-Nachschub | kein Lager und keine Rucksäcke (ein getragener Wearable Backpack öffnet sich nur mit der Serveroption «Enable Self Interaction»), kein tragbarer Werktisch; ohne Werkzeug in der Liste passiert nichts |

## Bauen und prüfen

In `forge-1.12.2/`, `JAVA_HOME` auf JDK 25, Temurin 8 in `../.jdk/`, Baritone-Jar in `libs/`,
`org.gradle.java.installations.paths` mit beiden JDKs in der `gradle.properties` des Gradle-Ordners:

    ..\gradlew.bat -p . build

`build` baut das Release-Jar, prüft es auf Java 8 (`verify/CheckJar.java`) und lässt die Tests von
core laufen. Release: `build/libs/kyrox-client-forge-1.12.2-0.1.3.jar`.

## Selbsttest

    powershell -ExecutionPolicy Bypass -File selftest.ps1 -Parts menu,basic,items -Minutes 12

Startet ein echtes, obfuskiertes 1.12.2 ohne sichtbares Fenster (`-javaagent` mit
`-hiddenwindow.jar`: LWJGL zeichnet in ein nie angezeigtes AWT-Fenster, Splash aus). Das ist mit
einem reinen LWJGL-Programm belegt, mit Minecraft noch nicht.

Aufwand bis hierher: eine Sitzung. Offen: Testläufe und Korrekturen (Schätzung wenige Stunden),
danach ein Versuch mit dem installierten Pack. Kampfwerte für RLCraft sind ein eigenes, offenes Thema.

Im Pack: `python forge-1.12.2/pack.py <PrismLauncher-Ordner> <Instanz> testinstanz/rl <Teile>` legt die Kopie an,
`forge-1.12.2/packtest.ps1 -Target testinstanz/rl` startet sie.
