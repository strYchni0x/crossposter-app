package org.willnat.crossposter.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

/** Einzige Stelle fuer die Versionsnummer: app/build.gradle.kts liest sie von hier. */
const val APP_VERSION = "1.0.0"

/** Erhoehen, wenn sich die Nutzungsbedingungen wesentlich aendern; die App fragt dann erneut. */
const val TERMS_VERSION = 1

private const val SITE = "https://strychni0x.github.io/crossposter-app"
const val PRIVACY_URL = "$SITE/datenschutz.html"
const val TERMS_URL = "$SITE/nutzungsbedingungen.html"
const val SOURCE_URL = "https://github.com/strYchni0x/crossposter-app"

/** Einmalige Zustimmung vor der ersten Nutzung (Google Play verlangt sie fuer Apps, mit denen man Inhalte veroeffentlicht). */
@Composable
fun TermsScreen(onAccept: () -> Unit) {
    val uri = LocalUriHandler.current
    Column(
        Modifier.widthIn(max = 720.dp).verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Willkommen bei Crossposter", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Crossposter schickt deine Beiträge direkt von diesem Gerät an deine Konten bei Bluesky und Mastodon. " +
                "Es gibt keinen eigenen Server, keine Werbung und keine Auswertung.",
        )
        Text("Bevor es losgeht", style = MaterialTheme.typography.titleMedium)
        Text(
            "Du bist für deine Beiträge selbst verantwortlich. Nicht erlaubt sind rechtswidrige Inhalte, Hass und " +
                "Hetze, Belästigung, Drohungen, Gewaltverherrlichung, sexuelle Inhalte mit Minderjährigen, Spam und " +
                "Inhalte, an denen du keine Rechte hast.",
        )
        Text(
            "Zusätzlich gelten die Regeln von Bluesky und deiner Mastodon-Instanz. Dort kannst du auch Beiträge " +
                "melden und Konten blockieren; Crossposter zeigt keine Beiträge anderer an.",
        )
        Column {
            TextButton(onClick = { uri.openUri(TERMS_URL) }) { Text("Nutzungsbedingungen lesen") }
            TextButton(onClick = { uri.openUri(PRIVACY_URL) }) { Text("Datenschutzerklärung lesen") }
        }
        Button(onClick = onAccept, modifier = Modifier.fillMaxWidth()) { Text("Nutzungsbedingungen zustimmen") }
    }
}

@Composable
fun AboutSection() {
    val uri = LocalUriHandler.current
    Column {
        Text("Über Crossposter", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
        Text(
            "Version $APP_VERSION. Freie Software unter der GNU GPL, Version 3 oder später. " +
                "Kein Angebot von Bluesky oder Mastodon.",
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(onClick = { uri.openUri(PRIVACY_URL) }) { Text("Datenschutzerklärung") }
        TextButton(onClick = { uri.openUri(TERMS_URL) }) { Text("Nutzungsbedingungen") }
        TextButton(onClick = { uri.openUri(SOURCE_URL) }) { Text("Quellcode auf GitHub") }
    }
}
