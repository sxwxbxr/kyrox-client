# Kyrox Client für Forge 1.20.1 (47.4.20, Java 17)

Gleiche Funktionen, Ids und Texte wie `neoforge-26.1.2`; `core/` wird unverändert mitgebaut.

## Bauen

Braucht in `libs/` (nicht in git): `baritone-api-forge-1.10.1.jar` (GitHub-Release cabaletta/baritone v1.10.1) und
`curios-forge-5.14.1+1.20.1.jar` (aus einem Pack). Gradle läuft mit JDK 25, übersetzt wird mit Java 17.

    ./gradlew --priority low --max-workers=3 :core:test :forge-1.20.1:build :forge-1.20.1:reobfTestJar :forge-1.20.1:reobfHiddenJar

In `build/libs/`: die Mod, die Testfassung (`-selftest`) und `hiddenwindow` (nur für Tests).

## Unbeaufsichtigter Test an einer Kopie eines Packs

Aus der Wurzel des Repos; die Instanz und der Launcher werden nur gelesen, der Launcher muss die Version schon einmal gestartet haben.

    python forge-1.20.1/tools/pack.py "$APPDATA/PrismLauncher" "Fear Nightfall- Remains of Chaos" testinstanz/fn menu,basic
    sh tools/quiet.sh testinstanz/fn/game
    powershell -File forge-1.20.1/tools/selftest.ps1 -Game testinstanz/fn/game

Testteile: `menu,basic,items,farm,curios,losing,auras,criticals,bunker,fight,baritone,rest,again,tactics,group,flight,afkshort,afkcheck,afk`.
Ergebnis in `testinstanz/fn/game/selftest.log`, Zeilen mit `SELFTEST`.

## Abweichungen von der Vorlage

- Schild ist, was Forge `SHIELD_BLOCK` zuschreibt; Totem sind das Vanilla-Totem und `avaritia:infinity_totem`.
  `voidtotem` schützt nur vor der Leere und wird nicht als Todesschutz behandelt.
- ESP und Xray zeichnen mit reinem Vanilla-Code, ohne Klassen von Embeddium oder Oculus.
- Xray sucht ab Werk `#forge:ores`.
- Die Testfassung prüft bei Totems nur die, die es in 1.20.1 ohne Datenpack gibt.
