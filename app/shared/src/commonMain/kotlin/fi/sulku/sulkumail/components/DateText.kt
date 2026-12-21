package fi.sulku.sulkumail.components

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Instant

/** For lists: the time today, `24.12.` this year, and `24.12.2025` before that. */
internal fun shortDateOf(epochMillis: Long): String {
    val received = localTimeOf(Instant.fromEpochMilliseconds(epochMillis))
    val today = localTimeOf(Clock.System.now()).date
    return when {
        received.date == today -> received.timeText()
        received.year == today.year -> "${received.day}.${received.month.number}."
        else -> received.date.text()
    }
}

/** E.g. `24.12.2026 9:05`. */
internal fun dateTimeOf(epochMillis: Long): String {
    val time = localTimeOf(Instant.fromEpochMilliseconds(epochMillis))
    return "${time.date.text()} ${time.timeText()}"
}

private fun localTimeOf(instant: Instant): LocalDateTime = instant.toLocalDateTime(TimeZone.currentSystemDefault())
private fun LocalDate.text() = "$day.${month.number}.$year"
private fun LocalDateTime.timeText() = "$hour:${minute.toString().padStart(2, '0')}"
