# Rüstungen mit Strom oder Schild (geplant nach 0.2.0 Prerelease 4)

Noch nicht gebaut. Vorgaben vom 30.12.2026, 22:53 und 22:58.

## Verhalten

- Ladung und Schildpunkte zählen als zusätzliches Leben.
- Die Aufladung läuft während des Kampfs weiter. Es zählt die gemessene Nettorate über wenige Sekunden:
  Zeit bis zur Reserve gegen Zeit, bis der Gegner tot ist.
- Fällt die Aufladung aus, gilt sofort Rate 0, nicht der geglättete Wert.
- In der Deckung warten, bis die Ladung über der Reserve liegt. Steigt sie nicht mehr: eingemauert bleiben und stoppen.
- Die Schätzung passt sich an echte Treffer an. Abgefangene Treffer senken den gelernten Schaden nie:
  Schaden ohne Schutz und abgefangener Anteil werden getrennt gemerkt.
- AFK-Mining warnt vor dem Start bei wenig Ladung und stoppt im Bunker, wenn der Strom ausgeht.
- Reserve ab Werk 25 %.

## Menü

- Reserve und Schwellen liegen in einem zugeklappten Bereich «Erweitert». Auf der normalen Seite steht nur ein Schalter.
- Den Bereich bekommen alle Funktionen, selten gebrauchte Regler ziehen dorthin um. Schlüssel und
  gespeicherte Werte bleiben. Eintrag in `kyrox-notes.txt`.

## Belegt aus den Jars von ATM10 8.8

- Mekanism 10.7.19.85: `CommonPlayerTickHandler.onEntityAttacked` verringert den Schaden vor der Rüstung oder
  bricht den Treffer ab. `gear.toml`: `unspecifiedDamageReductionRatio = 1.0`, nur mit vollem Set und genug Strom.
- Draconic Evolution 3.1.4.633: `ShieldControlEntity.tryBlockDamage(LivingDamageEvent.Pre)` zieht den Schaden nach
  der Rüstung von den Schildpunkten ab. `onShieldHit` setzt die Abklingzeit bei jedem Treffer neu. Die Anzeige im
  Spiel (`ShieldHudElement`) liest `getShieldPoints`, `getShieldCapacity`, `getShieldCoolDown` und `getOPStored`.
- In der ATM11-Kopie fehlen beide.

Offen: Ladung von Mekanism beim Client, Rüstungen von Just Dire Things.

## Tests

Volle, halbe und fast leere Ladung; Leerlaufen mitten im Kampf; Aufladung schneller und langsamer als der
Verbrauch; Aufladung fällt mitten im Kampf aus; alte Einstellungen nach dem Umzug in «Erweitert» erhalten.
