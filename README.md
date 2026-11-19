# Crossposter

Sofort-Posts an mehrere Bluesky- und Mastodon-Konten gleichzeitig. Kein Server, keine Planung:
die App spricht direkt mit den APIs, Zugangsdaten bleiben im Systemspeicher des Geräts.

## Aufbau

| Modul  | Inhalt |
|--------|--------|
| `core` | Kotlin Multiplatform (Desktop-JVM + Android). API-Logik (Ktor Client, kotlinx.serialization), Zeichenzählung, Bluesky-Facets, Kontenverwaltung. |
| `app`  | Compose-Multiplatform-Oberfläche für Android, Windows und Linux: Verfassen mit Zähler je Konto, Kontenverwaltung, Android-„Teilen“-Ziel. |
| `cli`  | Kleines Kommandozeilenwerkzeug auf Basis von `core`. |

Geplant: Bilder mit Alt-Text.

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
.\gradlew.bat :app:packageMsi                   # Windows-Installer (Linux: packageDeb)
```

## CLI

```powershell
$c = ".\cli\build\install\crossposter\bin\crossposter.bat"
& $c add-bluesky name.bsky.social
& $c add-mastodon mastodon.social
& $c accounts
& $c check "Hallo #Diepholz https://example.com"
& $c post --lang de "Hallo #Diepholz https://example.com"
```

Für Emojis unter Windows den Text lieber per `--file text.txt` (UTF-8) oder Standardeingabe (`-`) übergeben.

## Lizenz

GPL-3.0-or-later, siehe [LICENSE](LICENSE).
