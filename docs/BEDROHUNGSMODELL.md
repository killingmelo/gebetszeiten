# Bedrohungsmodell

Für alle, die am Code arbeiten: was geschützt wird, wo das im Code durchgesetzt ist und was bewusst
kein Thema ist. Für Nutzer gilt `PRIVACY.md`.

## Was zu schützen ist

| Gut | Warum | Wo |
|---|---|---|
| Richtige Zeiten | Der eigentliche Schaden wäre eine falsche Zeit, die amtlich aussieht. | `PrayerProvider.kt`, `core-prayertimes/.../officialtimes/` |
| Gewählter Ort, Favoriten, Einstellungen | Persönlich. Schon die Nutzung kann auf die Religion schließen lassen. | nur lokal (DataStore auf Telefon und Uhr, `%APPDATA%\Gebetszeiten` am PC) |
| Verweis auf eine eigene Aḏān-Datei | Zeigt auf eine Datei des Nutzers. | `AdhanSettings.kt`, nur Leserecht auf die gewählte Datei |
| Signaturschlüssel, Play-Dienstkonto | Damit ließen sich Updates im Namen der App ausliefern. | nie im Repo |

Es gibt keine Konten, keinen eigenen Server, keine Analyse, keine Werbung und keine Standort-Berechtigung.

## Wer darf was, und wo das durchgesetzt wird

- **Unter Android hat nur die Variante `online` Internet.** Die Berechtigung steht allein in
  `net-diyanet/src/main/AndroidManifest.xml`, und das Modul hängt nur an `onlineImplementation`.
  `NoNetworkInSharedCodeTest` bewacht das.
- **Der Nutzer kann den Abruf am Telefon abschalten** (`SettingsRepository.kt`, `useOnline`). Die Uhr
  hat bewusst keinen eigenen Schalter; ohne Netzrecht gibt es dort die Variante `offline`.
- **Nur Einstiege, die das System braucht, sind von außen erreichbar:** Startbildschirm,
  Widget-Einstellung, auf der Uhr Kachel, Komplikation (beide mit System-Berechtigung) und der
  Empfänger für den Abgleich. Empfänger für Alarme und Neustart sowie der Aḏān-Dienst sind
  `exported="false"` (`app/src/main/AndroidManifest.xml`, `wear/src/main/AndroidManifest.xml`).
- **Ein veränderlicher `PendingIntent`:** `WidgetPin.kt`, weil der Startbildschirm beim Ablegen die
  Kennung des neuen Widgets einträgt. Er nennt den eigenen, nicht exportierten `WidgetPinReceiver`
  fest; dort ändert er nur das Aussehen dieses Widgets.
- **Einstellungen gehen nicht in die Sicherung:** `res/xml/backup_rules.xml` und
  `data_extraction_rules.xml` in `app` und `wear`.

## Was das Gerät verlässt

Nur HTTPS, nur GET, keine Schlüssel, keine Gerätekennung, keine Koordinaten. Jeder Server sieht die
IP-Adresse. Uhr und Desktop nutzen dieselben Quellen, ohne die Ortssuche in der letzten Zeile.

| Ziel | Gesendet | Code |
|---|---|---|
| `namazvakitleri.diyanet.gov.tr` | Kennung des Orts | `DiyanetDirectFetcher.kt` |
| `prayertimes.api.abdus.dev` | Kennung des Orts; Städtename, wenn die Kennung fehlt | `DiyanetProxyFetcher.kt` |
| `ezanvakti.emushaf.net` | Kennung des Orts | `EzanVaktiFetcher.kt` |
| `geocoding-api.open-meteo.com` | getippter Ortsname, wenn die eingebaute Liste nichts findet | `OpenMeteoGeocoder.kt` |

## Vertrauensgrenzen

1. **Antworten aus dem Netz** sind fremde Eingaben, auch die der Diyanet. Sie laufen durch eigene
   Parser, werden gegeneinander geprüft (`ScheduleCrossCheck.kt`, `SourceQuorum.kt`) und dürfen nie
   die App abstürzen lassen. Unlesbares wird verworfen, der alte Stand bleibt.
2. **Telefon und Uhr** gleichen sich über die Play-Dienste ab. Die Uhr prüft jede Nachricht und
   entscheidet nach Alter und Ort (`SyncDecision.kt`). Übertragen werden Zeiten, Verschiebung und der
   gewählte Ort (`WearSyncContract.kt`); dem Ort folgt die Uhr, solange der Nutzer das nicht abstellt.
3. **Eingebaute Tabellen** (`shared-assets/official/`) kommen aus `tools/diyanet-fetch/`.
   `OfficialAssetsIntegrityTest` prüft Form, Abdeckung und einen von Hand abgelesenen Tag.
4. **Vom Nutzer gewählte Tondateien** werden nur abgespielt, nie ausgewertet oder verschickt.

## Nicht im Bedrohungsmodell

Hier ist keine zusätzliche Vorsicht nötig:

- Jemand mit entsperrtem Gerät, Root-Zugriff oder Zugriff auf das Windows-Konto.
- Nachbauten und veränderte Fassungen. Der Code ist öffentlich (GPL-3.0), Verschleierung ist kein Ziel.
- Ausfall einer Quelle: Das ist ein Normalfall mit Hinweis im Bild, kein Angriff.
- Anmeldung, Rollen, Sitzungen, Datenbankregeln, CSRF: Die App hat nichts davon.

## Schlüssel

- **Öffentlich in Ordnung:** Paketname, Kennungen der Orte, Adressen der Quellen, Kontaktadresse aus
  `PRIVACY.md`, Prüfsummen unter `tools/`.
- **Nie ins Repo, in Protokolle oder in einen Chat:** `keystore.properties`, der Ordner `keystore/`
  samt Dienstkonto, `*.jks`, `*.keystore`. `.gitignore` deckt sie ab. Ein Debug-Build braucht nichts davon.

## Feste Regeln für Änderungen

1. Netzcode nur in `net-diyanet-core` und `app/src/online`. Uhr und Desktop rufen darüber ab.
2. Keine neue Berechtigung, kein neues Ziel im Netz und kein neues gesendetes Feld ohne Zustimmung des
   Herausgebers. Dann im selben Schritt `PRIVACY.md`, Store-Text und die Angaben zur Datensicherheit
   (`playstore/CHECKLISTE.md`) nachziehen.
3. Keine berechnete oder ungeprüfte Zeit als amtlich ausgeben. Ein Wächtertest, der rot wird, ist ein
   Befund und wird nicht angepasst.
4. Keine Telemetrie und keine Absturzberichte nach außen. Das Protokoll bleibt auf dem Gerät.
5. Neue Bestandteile bleiben `exported="false"`, außer das System verlangt es anders.
6. Upload in den Store und Release-Bau macht der Herausgeber. `playstore/play_upload.py` nie nebenbei starten.
