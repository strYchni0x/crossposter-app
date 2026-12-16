package org.willnat.crossposter.core.text

import java.text.BreakIterator
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

// Ab JDK 20 zaehlt BreakIterator erweiterte Graphem-Cluster (Emoji-ZWJ-Sequenzen als ein Zeichen).
actual fun graphemeCount(text: String): Int {
    if (text.isEmpty()) return 0
    val it = BreakIterator.getCharacterInstance()
    it.setText(text)
    var count = 0
    while (it.next() != BreakIterator.DONE) count++
    return count
}

actual fun currentTimestampIso(): String = Instant.now().truncatedTo(ChronoUnit.MILLIS).toString()

private val dateTimeFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm")

actual fun formatDateTime(epochMillis: Long): String =
    dateTimeFormat.format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))
