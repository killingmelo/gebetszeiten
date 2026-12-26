# Produktprinzipien

Zusammengezogen aus README, Store-Text und den Spezifikationen unter `docs/superpowers/specs/`.
Gestaltung steht in `DESIGN.md`, Datenschutz und Sicherheit in `docs/BEDROHUNGSMODELL.md`.

## Für wen und wofür

- Für Betende, die auf einen Blick wissen wollen, welches Gebet gilt, wie viel Zeit bleibt und wann
  das nächste beginnt. „Mehr will die App nicht, und das soll sie verlässlich tun“ (Store-Text).
- Mit den amtlichen Zeiten der Diyanet. Die App wird nicht von ihr herausgegeben und sagt das auch.
- Auf Telefon, Uhr und Windows-PC. Die Geräte dürfen sich nie widersprechen.
- „Zeiten verstehen“ ist ein Nachschlagewerk, vom Einsteiger bis zum Genauen, nach der hanafitischen Rechtsschule.

## Grundsätze

1. **Amtliche Zeiten oder keine.** Fehlt für einen Tag eine amtliche Zeit, steht dort ein Hinweis statt
   einer Zahl. Gerechnet wird nur, wenn der Nutzer den Notausgang selbst einschaltet, und dann ist die
   Zeit als „Berechnet“ gekennzeichnet. Amtlich geht immer vor.
2. **Sagen, was unsicher ist.** Widersprechen sich die Quellen, zeigt die App das. Eine vom Nutzer
   verschobene Zeit ist überall gekennzeichnet, auch auf der Uhr. Der Kompass sagt, ob er genau misst.
3. **Keine Daten.** Kein Konto, keine Werbung, keine Analyse, keine Standort-Berechtigung. Der Ort wird
   von Hand gewählt. Eine Variante ganz ohne Internet-Berechtigung bleibt baubar (`offline`).
4. **Akku.** Kein ständiger Dienst und kein Abfragen im Takt. Aufwachen zu den Gebetszeiten. Was nur
   die Anzeige betrifft (Restzeit, neuer Tag im Widget), weckt das Telefon nicht. Kachel und Komplikation
   zeichnen nur und gehen nie ins Netz. Wo die Zeiten eingebaut sind (Deutschland), fragen Telefon und Uhr
   nur etwa einmal im Monat nach Korrekturen.
5. **Still ab Werk.** Ton, Vibration und Aḏān gibt es nur, wenn der Nutzer sie einschaltet.
6. **Belegt oder weggelassen.** Religiöse Aussagen nur mit hanafitischem Direktzitat und Fundstelle
   (`docs/superpowers/specs/2026-10-28-zitate-belege.md`). Ein Zitat nie aus dem Gedächtnis ergänzen.
7. **Für alle lesbar.** Kontrast mindestens 4,5:1, Tippziele mindestens 48 dp, TalkBack, große Schrift,
   hell, dunkel und Hochkontrast.

## Ausdrücklich nicht

- Keine Zusätze, die vom Zweck ablenken (genannt sind Tasbīḥ, Qurʾān, Soziales).
- In „Zeiten verstehen“ kein Quiz, kein Lernfortschritt, kein „Wissen des Tages“, kein Einsteiger-Modus,
  keine anderen Rechtsschulen.
- Keine Übersetzung der App in weitere Sprachen.
- Keine Standortabfrage.
- Kein berechnetes Hiǧra-Datum am PC. Es kommt von der Diyanet oder fehlt.

## Wenn Ziele sich widersprechen

| Konflikt | Entscheidung |
|---|---|
| Lücke füllen oder richtig bleiben | Richtig bleiben. Hinweis zeigen, nie still schätzen. |
| Ort fehlt bei der Diyanet | Den nächsten Ort mit Zeiten anbieten (bis 60 km), der Nutzer entscheidet. Still zugeordnet wird nur bis 25 km. |
| Ort in anderer Zeitzone als das Gerät | Es gilt die Zeitzone des Orts. |
| Uhr und Telefon haben verschiedene Stände | Der frischere Stand am selben Ort gewinnt. |
| Uhr und Telefon haben verschiedene Orte | Die Uhr folgt dem Telefon. Nur wer an der Uhr selbst einen Ort wählt, behält ihn dort. |
| Moschee betet anders als die Tabelle | Eigene Verschiebung bis 60 Minuten, ab Werk aus, immer gekennzeichnet. |
| Mehr Funktion oder weniger Aufwachen | Weniger Aufwachen. Ausnahmen schaltet der Nutzer ein und sieht den Preis. |
| Schöner oder lesbarer | Lesbarer. Werte stehen in `DESIGN.md`. |

Begründungen: `docs/superpowers/specs/2026-09-14-amtliche-zeiten-oder-nichts-design.md`,
`2026-10-25-desktop-taskleiste-design.md`, `2026-10-28-design-neuausrichtung-design.md`,
`2026-11-06-verstehen-neu-design.md`. Bekannte Grenzen stehen in `docs/vor-dem-launch.md`.
