# Haushalt

Gemeinsames Hausarbeits-Dashboard für zwei Handys: große Kacheln, die sich wie ein Ladebalken
langsam füllen, bis die Aufgabe wieder dran ist. Antippen = erledigt, die Kachel leert sich wieder.

**App herunterladen (Android):**
https://github.com/saschaheusner89/Haushalt/releases/latest/download/haushalt.apk

## Bedienung

| Was | Wie |
|-----|-----|
| Aufgabe erledigt | Kachel **antippen**. Danach erscheint 5 Sekunden lang „Rückgängig“. |
| Aufgabe bearbeiten oder löschen | Kachel **lange drücken**. Dort lässt sich auch „Zuletzt erledigt“ korrigieren. |
| Neue Aufgabe | **Aufgabe erstellen**: Name, Symbol, Farbe, Laufzeit |
| Neuesten Stand holen | **Sync-Knopf** oben. Das passiert auch beim Öffnen der App. |

- In der Kachel steht groß, wann die Aufgabe dran ist (*in 3 Tagen*, *Morgen*, *Heute*) oder wie viele Tage sie drüber ist.
- Klein darunter stehen das letzte Erledigungsdatum und wer es war.
- Sortiert wird nach Dringlichkeit: Was als Nächstes dran ist, steht oben.
- Alle Kacheln passen immer auf einen Bildschirm. Spaltenzahl und Größe richten sich nach der Anzahl der Aufgaben, die Kacheln bleiben annähernd quadratisch.
- Der Sync-Knopf zeigt, wann zuletzt abgeglichen wurde. Der Punkt daran: grün = abgeglichen, orange = wird hochgeladen, rot = Fehler (Text steht oben rechts).
- Beim Öffnen der App wird automatisch abgeglichen.

### Morgen-Erinnerung

Unter ⚙ Einstellungen → *Morgen-Erinnerung* (beim ersten Start ist sie auf 08:00 eingeschaltet):

- Jeden Morgen zur eingestellten Uhrzeit kommt eine Benachrichtigung mit allem, was heute dran oder überfällig ist.
- Vorher holt die App den neuesten Stand von GitHub. Das klappt auch, wenn die App gar nicht offen war.
- Ist nichts fällig, bleibt es still.
- *Testen* schickt die Benachrichtigung sofort.
- Unter Android 13+ fragt die App einmal nach der Erlaubnis für Benachrichtigungen.

### Farbmodus

Unter ⚙ Einstellungen → *Farbmodus* gibt es zwei Modi:

- **Neon**: dunkel und leuchtend
- **Pastell**: hell und weich

Die Aufgabenfarben werden automatisch in ihr Pastell-Gegenstück übersetzt. Jedes Handy kann seinen eigenen Modus haben.

## Wie der Abgleich funktioniert

- Die Aufgaben liegen als `aufgaben.json` im Branch **`daten`** dieses Repos. Die App legt ihn beim ersten Speichern selbst an.
- Jede Änderung wird sofort hochgeladen und ist ein Commit mit lesbarer Nachricht, z. B. `✓ Bad putzen (Sascha)`.
  Der Verlauf ist unter *Einstellungen → Verlauf auf GitHub ansehen* zu sehen.
- Tippen beide fast gleichzeitig, führt die App die Stände pro Aufgabe zusammen.
  - Erledigungen werden vereinigt, es geht also nichts verloren.
  - Bei Name, Symbol, Farbe und Laufzeit gewinnt die neuere Änderung.
- Der Branch `daten` löst keinen APK-Build aus.
- Das Repo ist öffentlich, die Aufgabenliste ist also für alle lesbar. Schreiben kann nur, wer einen Token hat.

## Einrichtung

### 1. Secrets für den APK-Build (einmalig)

Unter **Settings → Secrets and variables → Actions → New repository secret** zwei Einträge anlegen.
Der Inhalt ist derselbe wie bei Flip 7:

- **`KEYSTORE_B64`**: derselbe Inhalt wie `FLIP7_KEYSTORE_B64`
- **`KS_PASS`**: derselbe Inhalt wie `FLIP7_KS_PASS`

`android/signing-cert.sha256` enthält den Fingerabdruck dieses Schlüssels. Der Build bricht ab, wenn ein anderer Schlüssel verwendet wird.

Danach baut GitHub bei jeder Änderung an `index.html` oder `android/` auf `main` die APK und veröffentlicht sie unter dem Link oben.
Vor jedem Update im `<title>` der `index.html` die Version hochzählen (`Haushalt · v2`).

### 2. Token für den Abgleich (einmalig)

1. https://github.com/settings/personal-access-tokens/new öffnen (Fine-grained token).
2. Einstellen:
   - **Token name**: z. B. `Haushalt-App`
   - **Expiration**: möglichst lang
   - **Repository access**: *Only select repositories* → `Haushalt`
   - **Permissions → Repository permissions → Contents**: *Read and write*
3. Token erzeugen und kopieren (beginnt mit `github_pat_`).
4. In der App beim ersten Start einfügen, später unter ⚙ Einstellungen.

Beide Handys können denselben Token benutzen. Wer etwas erledigt hat, merkt sich die App über den Namen, den jede:r beim ersten Start einträgt.
Läuft der Token ab, zeigt die App „Token ungültig oder abgelaufen“. Dann einen neuen anlegen und in den Einstellungen eintragen.

## Aufbau

- `index.html`: die komplette App (HTML/CSS/JS). Sie läuft auch im Browser.
- `android/`: schlanke WebView-Hülle, Build ohne Android-SDK (`android/build.sh`), App-Icon (`android/icon/`)
- `.github/workflows/build-apk.yml`: baut und veröffentlicht die APK

Paketname `io.github.saschaheusner89.haushalt` und Lade-Adresse `https://appassets.androidplatform.net/` nie ändern.
Sonst lässt sich die App nicht mehr als Update installieren, und Token und Name wären weg.
