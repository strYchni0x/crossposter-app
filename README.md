# Crossposter

<img src="design/icon-512.png" alt="App-Icon: grüne Sprechblase mit Verzweigung auf dunklem Grund" width="96">

Sofort-Posts an mehrere Bluesky- und Mastodon-Konten gleichzeitig. Kein Server, keine Planung:
die App spricht direkt mit den APIs, Zugangsdaten bleiben im Systemspeicher des Geräts.

## Aufbau

| Modul  | Inhalt |
|--------|--------|
| `core` | Kotlin Multiplatform (Desktop-JVM + Android). API-Logik (Ktor Client, kotlinx.serialization), Zeichenzählung, Bluesky-Facets, Kontenverwaltung. |
| `app`  | Compose-Multiplatform-Oberfläche für Android, Windows und Linux: Verfassen mit Zähler je Konto, Kontenverwaltung, Android-„Teilen“-Ziel. |
| `cli`  | Kleines Kommandozeilenwerkzeug auf Basis von `core`. |

### Bilder

Bis zu 4 Bilder pro Beitrag, je mit eigenem Alt-Text (Hinweis, solange einer fehlt). Auswahl über den
Dateidialog (Desktop) bzw. die Foto-Auswahl des Systems (Android, keine Speicherberechtigung); auf Android
nimmt die App auch Bilder aus dem „Teilen“-Menü an.

Vor dem Upload bereitet die App jedes Bild vor: JPEGs werden immer neu kodiert, das entfernt alle
EXIF-Daten (auch GPS) und wendet die EXIF-Drehung an. Bilder über 950 kB oder 2048 px werden verkleinert,
damit sie unter die Bluesky-Grenze von 1 MB passen. Kleine PNG/WebP/GIF bleiben unverändert.

- Bluesky: `com.atproto.repo.uploadBlob`, dann Embed `app.bsky.embed.images` mit `alt` und `aspectRatio`.
- Mastodon: `POST /api/v2/media` mit `description`, bei 202 warten bis verarbeitet, dann `media_ids`.
  Bildanzahl, Formate und Alt-Text-Länge kommen aus `/api/v2/instance`.

Die CLI kann noch keine Bilder.

### Gruppen

Im Tab „Konten“ lassen sich Gruppen anlegen, z. B. je ein Bluesky- und ein Mastodon-Konto; eine Gruppe kann
beliebig viele Konten enthalten. Im Tab „Verfassen“ stehen die Gruppen oben: ein Klick wählt alle ihre Konten,
ein zweiter wieder ab. Sind Gruppen angelegt, startet die App ohne Vorauswahl. Gespeichert in `groups.json`
neben `accounts.json`.

### Threads

Passt ein Text bei einem Konto nicht in einen Beitrag, postet die App ihn als Thread (abschaltbar unter
„Optionen“). Geteilt wird je Netzwerk nach dessen Zählregeln, bevorzugt an Absätzen, dann an Satzenden, sonst an
Leerzeichen; Links, Erwähnungen und Hashtags bleiben ganz. Jeder Teil endet mit „1/3“, „2/3“ …, Bilder hängen am
ersten Teil, höchstens 20 Teile. Bluesky: `reply` mit `root` und `parent`, Mastodon: `in_reply_to_id`. Bricht ein
Teil ab, bleiben die Teile davor online und die Meldung nennt, ab welchem Teil es fehlte. Vorschau im Verfassen-Tab;
CLI: `--thread`.

### Archiv

Der Tab „Archiv“ zeigt die zuletzt geposteten Beiträge mit Links und Fehlern je Konto. „Neu bearbeiten“ übernimmt
Text, Sprache, Bilder samt Alt-Text und Konten als Entwurf in „Verfassen“; gepostet wird erst von dort. Abgelegt
wird jeder Beitrag, der bei mindestens einem Konto angekommen ist. Wie viele bleiben, steht unter „Optionen“
(Voreinstellung 50, höchstens 500, 0 schaltet ab). Gespeichert unverschlüsselt und nur auf dem Gerät, im Ordner
`archive` neben `accounts.json`. Posts über die CLI landen nicht im Archiv.

### Netzwerke

- **Bluesky**: App-Passwort → `com.atproto.server.createSession` → `com.atproto.repo.createRecord`.
  Limit 300 Grapheme. Links, Erwähnungen (`@name.bsky.social`, per `resolveHandle`) und Hashtags
  werden als Facets mit UTF-8-Byte-Offsets gesetzt. Abgelaufene Sitzung → einmal neu anmelden.
- **Mastodon**: Access-Token pro Instanz, per OAuth-Out-of-Band (App registrieren, im Browser freigeben,
  Code einfügen) oder manuell angelegtem Token. Limit aus `/api/v2/instance` (Fallback v1, dann 500).
  Links zählen pauschal `characters_reserved_per_url`, `@name@instanz` zählt nur `@name`.
  `POST /api/v1/statuses` mit `Idempotency-Key`.

### Zugangsdaten

Kontenliste ohne Geheimnisse in `accounts.json` (`%APPDATA%\Crossposter` bzw. `~/.config/crossposter`).
App-Passwörter und Tokens im Systemspeicher:

- Windows: Anmeldeinformationsverwaltung (generische Anmeldeinformation `Crossposter:<konto-id>`)
- Linux: Secret Service über `secret-tool` (Paket `libsecret-tools`)
- Android: AES-GCM mit Schlüssel im Android Keystore, Geheimtext in privaten SharedPreferences

## Bauen und testen

JDK 17+ (getestet mit 21) und Android-SDK 36 (`local.properties` mit `sdk.dir`). Unter Windows z. B. mit dem JBR aus Android Studio:

```powershell
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat :core:jvmTest :app:desktopTest   # Tests; UI-Bilder landen in app/build/screenshots
.\gradlew.bat :app:run                          # Desktop-App starten
.\gradlew.bat :app:assembleDebug                # Android-APK
.\gradlew.bat :app:connectedDebugAndroidTest    # Bildvorbereitung auf angeschlossenem Gerät
.\gradlew.bat :app:packageMsi                   # Windows-Installer (Linux: packageDeb)
```

Veröffentlichung bei Google Play: [store/PLAY-CONSOLE.md](store/PLAY-CONSOLE.md). Die Store-Screenshots rendert
`PlayStoreScreenshots` nach `app/build/playstore`.

Alle Icons entstehen aus `design/make_icons.py` (Pillow nötig).

## CLI

```powershell
$c = ".\cli\build\install\crossposter\bin\crossposter.bat"
& $c add-bluesky name.bsky.social
& $c add-mastodon mastodon.social
& $c accounts
& $c groups
& $c check "Hallo #Diepholz https://example.com"
& $c post --lang de "Hallo #Diepholz https://example.com"
& $c post --group Verein "Nur an die Konten der Gruppe Verein"
```

Für Emojis unter Windows den Text lieber per `--file text.txt` (UTF-8) oder Standardeingabe (`-`) übergeben.

## Lizenz

GPL-3.0-or-later, siehe [LICENSE](LICENSE).
