# Schnittstelle zwischen `core` und der Minecraft-Schicht

`core/` ist reines Java 17 ohne Minecraft-Klassen und für alle Versionen gleich. Jede Minecraft-Version hat ein eigenes Modul,
das diese Klassen in ihr jar kompiliert. Vorlage für jedes neue Modul ist `neoforge-26.1.2`: gleiche Klassennamen, gleiche
Modul-Ids (`autofight`, `afkmining`, `muell` …), gleiche deutschen Texte, gleiches Menü.

## Was `core` erwartet und liefert

| Klasse | Die Minecraft-Schicht liefert | `core` antwortet |
|---|---|---|
| `Fight.decide(Self, List<Enemy>, List<Weapon>, Decision vorher)` | jeden Tick; `weapons` enthält immer mindestens die leere Hand, Schaden je Schlag vor Rüstung, Tempo in Ticks; `Enemy.hit` nach eigener Rüstung | Aktion, Ziel-Id, Index der Waffe, Begründung |
| `Afk.missing(Kit)` / `Afk.decide(State, leaves)` | Vorrat beim Start / Zustand jeden Tick | fehlende Dinge / weiter, Müll, Neustart, Ende (Notbunker), trennen |
| `Guard.tick` | Gegner und ob er erreichbar ist | ob Baritone pausieren muss |
| `Held.tick` | ob die Flucht verlangt war, Position und verlorenes Leben | ob die Figur festsitzt und was die nächsten 3 Sekunden kosten |
| `Resume.tick` | Pause, Auftrag und Position | ob Baritones Auftrag neu gegeben werden muss |
| `Dodge.next` | Schützen, Pfeile, begehbare Stellen | nächster Schritt oder `null` |
| `Bunker.plan` | volle Blöcke relativ zu den Füssen | Setzreihenfolge |
| `Damage`, `DamageMemory` | Rüstung, Schutz, Resistenz, Schwierigkeit / erlittene Treffer | Schaden / gelernter Schaden je Gegnerart |
| `TotemPlan`, `SortPlan`, `Setting`, `Kind`, `GroundFlag` | siehe Aufrufer in der Vorlage | |

## Regeln

- `core/` ändert nur, wer an 26.1.2 arbeitet. Wünsche aus einem Port werden gemeldet, nicht selbst eingebaut.
- Ein Port ändert nur sein eigenes Modul und die eine Zeile in `settings.gradle`.
- Alles Dauerhafte (Tasten, Pause von Baritone, Flight, Bunker) wird beim Trennen der Verbindung zurückgesetzt: ohne Spieler
  bekommt jede aktive Funktion `onDisable(null)`.
- Nichts registrieren, keine Netzwerkkanäle, kein Zugriff auf einen Server: die Mod muss nur im Client liegen.
- Mods wie Curios, Baubles und Baritone sind freiwillig und liegen hinter einer eigenen Link-Klasse.

## Möglichst viele Packs

- Kleinste Versionen in den Metadaten: NeoForge 26.1.2, Forge 47, Forge 14.23.5. Andere Mods sind nie Pflicht.
- Mixins sind nicht Pflicht (`"required": false`, `defaultRequire: 0`). `MixinCheck` merkt sich, welche wirklich greifen;
  `Modules.NEEDS` sagt, welche Funktion daran hängt. Fehlt eines, ist nur diese Funktion aus, mit Grund im Menü und im Log.
- Wirft eine Funktion beim Laufen einen Fehler, geht nur sie aus (`Modules.failed`).
- AFK-Mining startet nicht, wenn eine Schutzfunktion fehlt, und verlässt die Welt, wenn eine ausfällt.
- Geht die Arbeit nicht weiter (`END`: kein Weg, Inventar voll, Werkzeug, Essen), hält AFK-Mining Baritone an und wartet in `Shelter.stay`. Dieser
  Bunker öffnet sich nur durch Bewegen, seine Taste oder das Ausschalten von AFK-Mining. Lässt er sich nicht bauen oder hält er nicht, wird getrennt.
- Der Schalter `verlassen` gilt für jedes Trennen durch AFK-Mining, auch bei wenig Leben. Ist er aus, bleibt die Figur in jedem Fall in der Welt.
- Erkannt wird über Tags oder das Erzwörterbuch, Block-Entitys, Menü-Slots und Attribute, nicht über Mod-Ids.

## AutoFight und AFK-Mining

- «Mut automatisch» (`Courage`): aus Rüstung, Waffe und erlittenem Schaden. Der Regler zeigt den Wert und lässt sich nur
  von Hand stellen, wenn die Automatik aus ist. Beim AFK-Mining gibt es eine Obergrenze.
- «Eingreifen im Umkreis» (`Reach`): nur mit Sicht oder kurzem begehbarem Weg. Gegner hinter Wänden zählen nicht, ausser
  sie treffen trotzdem.
- Brücken: Baritone darf Bruchstein und Ähnliches setzen, solange genug für einen Bunker übrig bleibt. Beim Ausschalten
  gelten Baritones alte Einstellungen wieder.
- Volles Inventar (`Depot`): zuerst Müll weg, dann in mitgebrachte `minecraft:chest`, die die Mod selbst setzt. Hinein kommt, was
  seit dem Start dazugekommen ist, nie Totems und nie die letzten 64 Bunkerblöcke. Kommt ein Gegner, geht das Fenster zu und
  es geht danach in derselben Kiste weiter. Orte stehen in der Einstellung `kistenorte`. Rucksäcke werden nicht benutzt.

## NeoForge 1.21.1

`neoforge-1.21.1` ist aus `neoforge-26.1.2` abgeleitet, mit gleichen Klassen- und Methodennamen (gebaut gegen 21.1.268, Java 21).
Aus `forge-1.20.1` stammen Zeichnen (ESP, Xray, Werte am Ziel), Mixins und Eingabe.

- Rezepte kommen wie in 1.20.1 vollständig aus dem `RecipeManager`, nicht aus Rezeptbuch-Paketen.
- Schild: keine `BlocksAttacks`-Komponente, die Verzögerung ist fest 5 Ticks, Äxte über `canDisableShield`.
- Keine Speere und keine `PIERCING_WEAPON`; Totem ist nur `minecraft:totem_of_undying` (und das von Avaritia).
- `libs/`: Baritone ist das offizielle Release v1.11.3 (`baritone-api-neoforge-1.11.3.jar`), die übrigen Jars stammen aus ATM10.
- Test: `tools/selftest.ps1 -Project neoforge-1.21.1` (Ordner `run/selftest-1.21.1`), ohne Mod auf dem Server:
  `tools/afk.sh afkshort 10 neoforge-1.21.1` (Ordner `run/server-1.21.1`), Pack: `tools/atm.py <Launcher> <Kopie> <Teile> 21.1.268 1.21.1 3.3.3`.

In ATM10 scheitert das Laden von Baritones Blockdaten (`Registry neovitae:sentient_upgrades not found`, ausgelöst im Befehls-Event von Neo Vitae). Baritone fängt das je Block ab und kennt dann keine Beute: `#mine` baut ab, läuft aber liegengebliebenen Drops nicht nach und kann keine Stückzahl zählen (Kyrox gibt keine vor). Das Spiel friert dadurch nicht ein. Der AFK-Selbsttest braucht eine normale Welt; im Einzelspieler kann er nach einem Verlassen nicht neu beitreten.

## Neue Version

1. `version` in `build.gradle` setzen, zum Beispiel `0.2.0-prerelease5` (gilt auch für 1.12.2).
2. Zuoberst in `core/src/main/resources/kyrox-notes.txt` einen Eintrag schreiben, das Format steht am Anfang der Datei. Ohne ihn schlägt der Bau fehl.
3. Geänderte Werte aus dem Diff holen, nicht aus dem Kopf, auch Konstanten. `NotesTest` vergleicht jeden Wert mit Quellenangabe mit dem Code von 1.21.1.
4. Ändert sich ein Standardwert: gespeicherte Einstellungen bleiben, darum gehört ein Hinweis (`@`) in den Eintrag.
