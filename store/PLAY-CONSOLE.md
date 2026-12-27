# Veröffentlichung bei Google Play

Stand der Anforderungen: 27. Dezember 2026. Alles zum Einfügen liegt in `store/de-DE/`, die Grafiken in `design/playstore/`.

## 1. Upload-Schlüssel und AAB

Einmalig den Schlüssel anlegen. Das Skript fragt nach einem neuen Passwort und schreibt `crossposter-upload.jks` und
`keystore.properties` in den Projektordner (beide stehen in `.gitignore`):

```powershell
powershell -ExecutionPolicy Bypass -File .\tools\upload-schluessel.ps1
```

Danach bauen:

```powershell
$env:JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat :app:clean :app:bundleRelease
```

Ergebnis: `app/build/outputs/bundle/release/app-release.aab`. Ohne `keystore.properties` ist es unsigniert, Play lehnt es dann ab.
Schlüsseldatei und Passwort außerhalb des Rechners sichern.

Für jede neue Version `versionCode` in `app/build.gradle.kts` und `APP_VERSION` in `About.kt` erhöhen.

## 2. App anlegen

- Name: Crossposter, Standardsprache: Deutsch (de-DE), App, kostenlos
- Paketname: `org.willnat.crossposter` (nach dem ersten Upload endgültig)
- App-Signatur durch Google Play annehmen

## 3. Store-Eintrag

| Feld | Quelle |
|---|---|
| App-Name, Kurzbeschreibung, Beschreibung | `store/de-DE/*.txt` |
| App-Symbol, Vorstellungsgrafik | `design/playstore/icon-512.png`, `feature-graphic-1024x500.png` |
| Screenshots Smartphone | `design/playstore/phone/` |
| Screenshots 7"- und 10"-Tablet | `design/playstore/tablet/` |
| Kategorie | Soziale Netzwerke |
| Kontakt | E-Mail-Adresse, optional https://strychni0x.github.io/crossposter-app/ |

## 4. App-Inhalte

| Erklärung | Antwort |
|---|---|
| Datenschutzerklärung | https://strychni0x.github.io/crossposter-app/datenschutz.html |
| Werbung | Nein |
| App-Zugriff | „Funktionen eingeschränkt“, Testzugang angeben, siehe unten |
| Zielgruppe | 18 und älter (vermeidet die Vorgaben für Familien-Apps) |
| Nachrichten-App, Gesundheit, Finanzen, Behörde | Nein |
| Werbe-ID | Nein |

**Testzugang:** Ohne Konto lässt sich die App nicht prüfen. Dafür ein eigenes Bluesky-Testkonto anlegen, kein echtes. In
Bluesky ein App-Passwort erzeugen und Handle und App-Passwort in der Play Console eintragen. Anleitung für die Prüfer:

> The app is in German. 1. Tap "Nutzungsbedingungen zustimmen" (accept terms). 2. Tab "Konten", tap "+ Bluesky", enter the
> handle and app password given here, tap "Anmelden". 3. Tab "Verfassen", type a text, tap "Posten". The post is published
> on this test account. The app only publishes the user's own posts. It does not display content from other users.

**Altersfreigabe (IARC):** Kategorie „Soziale Netzwerke / Kommunikation“. Nutzer können Inhalte veröffentlichen und teilen:
Ja. Standortfreigabe, Käufe, Glücksspiel, Gewalt- oder Sexualinhalte der App: Nein.

## 5. Datensicherheit

Google zählt als „erheben“ alles, was die App vom Gerät sendet, auch wenn es nur an Bluesky oder Mastodon geht.

- Erhebt oder teilt die App Nutzerdaten? **Ja**
- Alle Daten bei der Übertragung verschlüsselt? **Ja** (die Android-App lässt nur HTTPS zu)
- Kontoerstellung: **In der App lässt sich kein Konto erstellen**, Anmeldung mit extern angelegten Konten
- Möglichkeit, Löschung zu beantragen? **Nein** (es gibt keine Daten beim Entwickler; lokale Daten löscht man in der App)

| Datentyp | Erhoben | Geteilt | Kurzlebig | Pflicht | Zweck |
|---|---|---|---|---|---|
| Personenbezogene Daten → Nutzer-IDs | Ja | Nein | Nein | Erforderlich | App-Funktionen, Kontoverwaltung |
| Fotos und Videos → Fotos | Ja | Nein | Nein | Optional | App-Funktionen |
| App-Aktivitäten → Andere von Nutzern erstellte Inhalte | Ja | Nein | Nein | Erforderlich | App-Funktionen |

„Geteilt: Nein“, weil Google Übertragungen ausnimmt, die der Nutzer selbst auslöst und erwartet.

## 6. Richtlinie zu nutzergenerierten Inhalten

Erfüllt: Zustimmung zu den Nutzungsbedingungen vor der ersten Nutzung, verbotene Inhalte sind dort benannt. Die Richtlinie
verlangt außerdem Melden und Blockieren in Apps, die fremde Inhalte zugänglich machen. Crossposter zeigt keine; Melden und
Blockieren gehen in den Netzwerken. Ob Google das so sieht, zeigt erst die Prüfung. Antwort bei einer Rückfrage:

> Crossposter is a publishing tool only. It sends the user's own posts to the user's own Bluesky and Mastodon accounts. It has
> no feed, no profiles, no search, no messages, and never displays content from other users, so there is no third-party
> content or user to report or block inside the app. Users must accept the terms of use, which define objectionable content,
> before first use. Reporting and blocking are provided by the networks where the posts are published.

## 7. Test und Freigabe

1. Interner Test: AAB hochladen, über Play installieren, einmal echt posten.
2. Privates Entwicklerkonto, angelegt nach dem 13. November 2023: geschlossener Test mit mindestens 12 Testern, die 14 Tage
   ohne Unterbrechung angemeldet sind, danach Produktionszugriff beantragen. Das gilt je App.
3. Produktion. Länder: Die App ist nur auf Deutsch, also zum Start Deutschland, Österreich, Schweiz.

## Vor dem Einreichen

- [ ] GitHub Pages liefert Datenschutzerklärung und Nutzungsbedingungen aus
- [ ] Upload-Schlüssel angelegt und gesichert
- [ ] Signiertes AAB gebaut
- [ ] Bluesky-Testkonto für die Prüfer
