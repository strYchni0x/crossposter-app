package org.willnat.crossposter.core.text

/** Anzahl der Graphem-Cluster (so zaehlen Bluesky und Mastodon). */
expect fun graphemeCount(text: String): Int

/** Aktueller Zeitpunkt als ISO-8601 in UTC, z. B. 2026-11-19T10:00:00.000Z. */
expect fun currentTimestampIso(): String

/** Datum und Uhrzeit in Ortszeit, z. B. 19.11.2026, 10:05. */
expect fun formatDateTime(epochMillis: Long): String
