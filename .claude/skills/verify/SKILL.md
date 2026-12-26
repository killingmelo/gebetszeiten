---
name: verify
description: Prüft Änderungen an der Gebetszeiten-App (Telefon, Uhr, Desktop, Zeitenquellen, Texte, Tabellen) Ende zu Ende. Nach jeder Änderung an diesem Projekt anwenden, bevor etwas als fertig gemeldet wird und vor einem PR.
---

# Änderungen prüfen

Eine falsche Zeit ist der schlimmste Fehler dieser App. Bei allem, was Zeiten berührt, zählt nur der
Vergleich mit amtlichen Werten. Regeln: `docs/PRODUCT.md`, `docs/BEDROHUNGSMODELL.md`, `DESIGN.md`.

## Vorbereitung

- **JDK 21.** Mit JDK 25 bricht der Build ab und nennt als Grund nur die Versionsnummer.
- Aufruf unter Linux und in der Cloud: `bash gradlew …` (die Datei ist nicht ausführbar
  eingecheckt). Unter Windows `.\gradlew.bat …`, in Git Bash ebenfalls `bash gradlew …`.
- **Android SDK (Plattform 36)** nur für `:app`, `:wear` und `:net-diyanet`. Ort über die Variable
  `ANDROID_HOME` angeben, keine `local.properties` einchecken. Fehlt es, meldet Gradle „SDK location not found“.
- Bei wenig Speicher: `--no-daemon --max-workers=2 -Dorg.gradle.jvmargs=-Xmx1536m`.
- Kein Keystore nötig. Release-Bundles, `playstore/play_upload.py` (lädt in den Store) und volle Läufe
  von `tools/diyanet-fetch` nur auf ausdrückliche Bitte.

## Schnell, ohne SDK und ohne Gerät (auch für die Cloud)

```bash
bash gradlew :core-prayertimes:test :net-diyanet-core:test
```

Deckt Rechnung, Quellenwahl, Abgleich der drei Quellen und das Lesen gespeicherter Diyanet-Seiten ab, ohne Netz.
Desktop: `bash gradlew :desktop:test`. Alle Test-, Lint- und Baubefehle hier sind unter Windows und Linux belegt.

## Voll, mit SDK, ohne Gerät

```bash
bash gradlew :net-diyanet:testDebugUnitTest
bash gradlew :app:testOnlineDebugUnitTest :app:testOfflineDebugUnitTest
bash gradlew :wear:testOnlineDebugUnitTest :wear:testOfflineDebugUnitTest
bash gradlew :app:lintOnlineDebug
bash gradlew :app:assembleOnlineDebug
```

`online` ist die veröffentlichte Variante, `offline` hat kein Internetrecht. Beide müssen grün sein.
Stand 26.12.2026: Tests core 227, net-diyanet-core 61, desktop 100, net-diyanet 10, app 734 online und
726 offline, Uhr je 55; Lint 0 Fehler, 45 Warnungen (16 davon: vier API-Hinweise je neuer Widget-Größe). Weniger Tests oder mehr Warnungen erklären.
Je Aufgabe 19 bis 99 Sekunden (Windows, gefüllter Gradle-Cache).
Symbole: `python tools/app-icon/build_app_icon.py --check` (braucht Pillow), `python tools/notification-icons/build_icons.py --check`.

## Stimmen die Zeiten?

| Geändert | Test | Vergleich |
|---|---|---|
| Rechnung | `YearCompareTest`, `OfficialDiyanetWindowTest`, `EdgeCaseAuditTest` | Nürnberg 2026, 365 amtliche Tage. Mit `--info` steht die Abweichung je Gebet im Protokoll (`YEAR-COMPARE`): Faǧr höchstens 23, ʿIšāʾ 19, sonst 2 Minuten. Das darf nicht wachsen. |
| Quellen, Parser | `DiyanetYearPageParserTest`, `SourceQuorumTest`, `ScheduleCrossCheckTest`, `DaySourceOrderTest` | gespeicherte Diyanet-Seiten |
| Tabellen, Orte | `OfficialAssetsIntegrityTest`, `CoverageAssetTest`, `WorldIndexIntegrityTest` | ein von Hand abgelesener Tag |
| Zeitzone, Ersatzort | `PlaceZoneTest`, `OfficialAlternativeTest`, `WearZoneTest`, `PlaceZonesTest` | Helsinki, Loviisa und Porvoo |

Hohe Breiten: `EdgeCaseAuditTest` prüft dort nur Reihenfolge und Grenzen, keine amtlichen Werte. Wer
daran etwas ändert, liest für Helsinki (Kennung 12929) einen Sommer- und einen Wintertag auf
`namazvakitleri.diyanet.gov.tr` ab (nur lesend) und vergleicht alle sechs Zeiten.

## Am Emulator oder Telefon (ohne Gerät, etwa in der Cloud, nicht prüfbar)

`bash gradlew :app:installOnlineDebug` installiert „Gebetszeiten Test“ neben der echten App. Sie ruft echte
Zeiten ab, nur lesend. Den Emulator zuerst auf Europe/Berlin stellen, er startet mit UTC.

Zum Weitergeben und für jede Aussage über den Akku `assembleOnlineProbe` bauen (`:app` und `:wear`): optimiert
wie im Store, Kennung, Name und Schlüssel wie Debug, installiert sich also darüber. Debug läuft ohne
Optimierung und verbraucht mehr.

- **Zeiten, Orte:** frische Installation, Ort wählen, alle sechs Zeiten mit der Diyanet-Seite
  vergleichen. Koordinaten in der Nordsee: Hinweis, keine Zahl. Notausgang an: Kennzeichen
  „Berechnet“. Wieder aus: Hinweis zurück, genau eine Meldung „pausiert“. Dasselbe im Flugmodus.
- **Oberfläche:** hell, dunkel, Hochkontrast, 360×640, große Schrift, TalkBack. **Widgets:** 2×1, 2×2,
  4×1, 4×2, zwei Widgets mit verschiedenen Einstellungen.
- **Erinnerungen und Aḏān, echtes Telefon:** Sperrbildschirm, Ruhezustand, Stopp per
  Lautstärketaste, „Nicht stören“, Anruf, Kopfhörer.
- **Uhr:** Kachel, Komplikation, eigener Ort. Der Abgleich mit dem Telefon braucht ein gekoppeltes Paar.
- **Desktop, nur Windows:** `bash gradlew :desktop:run --args="--demo-settings --shot=build/s.png"` öffnet
  kurz das Fenster mit einem Wegwerf-Ordner, legt je Reiter ein Bild unter `desktop/build/` ab und
  beendet sich. Für einen echten Start `GEBETSZEITEN_DATA_DIR` auf einen leeren Ordner setzen, sonst
  gelten die eigenen Einstellungen.

## Fallen

- `FROM-CACHE` oder `UP-TO-DATE` heißt: nicht gelaufen. `--rerun` hinter die Aufgabe setzen.
- JVM-Tests sehen keine Unterschiede zu Android: Reguläre Ausdrücke mit nacktem `]` oder `}` stürzten
  erst auf dem Gerät ab, zu neue Aufrufe (kleinste Version 26) findet nur Lint.
- `OfficialAssetsIntegrityTest` wird von selbst rot, wenn die Tabellen auslaufen (ab 01.11.2027). Dann
  die Tabellen erneuern (`tools/diyanet-fetch/README.md`), nie den Test anpassen.
- `CopyRulesTest` liest nur `app/src/main`. Texte in `wear`, `desktop` und `app/src/online` selbst auf
  Gedankenstriche und DMG-Umschrift durchsehen.
- Quelltexte nicht mit `Get-Content`/`Set-Content` umschreiben, das zerstört Umlaute und Umschrift.

## Als geprüft gilt

Befehl, Ergebnis mit Testzahl und, bei sichtbaren Änderungen, ein Bild vom Gerät oder Fenster. Bei
Zeiten zusätzlich Ort, Datum und die amtlichen Werte daneben. Was ein Gerät braucht und nicht lief,
offen als „nicht geprüft“ nennen.
