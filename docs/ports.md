# Schnittstelle zwischen `core` und der Minecraft-Schicht

`core/` ist reines Java 17 ohne Minecraft-Klassen und für alle Versionen gleich. Jede Minecraft-Version hat ein eigenes Modul,
das diese Klassen in ihr jar kompiliert. Vorlage für jedes neue Modul ist `neoforge-26.1.2`: gleiche Klassennamen, gleiche
Modul-Ids (`autofight`, `afkmining`, `muell` …), gleiche deutschen Texte, gleiches Menü.

## Was `core` erwartet und liefert

| Klasse | Die Minecraft-Schicht liefert | `core` antwortet |
|---|---|---|
| `Fight.decide(Self, List<Enemy>, List<Weapon>, Decision vorher)` | jeden Tick; `weapons` enthält immer mindestens die leere Hand, Schaden je Schlag vor Rüstung, Tempo in Ticks; `Enemy.hit` nach eigener Rüstung | Aktion, Ziel-Id, Index der Waffe, Begründung |
| `Afk.missing(Kit)` / `Afk.decide(State)` | Vorrat beim Start / Zustand jeden Tick | fehlende Dinge / weiter, Müll, Neustart, trennen |
| `Guard.tick` | Gegner und ob er erreichbar ist | ob Baritone pausieren muss |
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
