package fi.sulku.sulkumail.data

import fi.sulku.sulkumail.data.model.SyncWindow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

class SyncWindowTest {
    private val addedAt = Instant.parse("2026-12-14T12:00:00Z")

    @Test
    fun countsBackFromWhenTheAccountWasAdded() {
        assertEquals(addedAt - 7.days, SyncWindow.WEEK.since(addedAt))
        assertEquals(addedAt - 365.days, SyncWindow.YEAR.since(addedAt))
    }

    @Test
    fun allDownloadsEverything() {
        assertNull(SyncWindow.ALL.since(addedAt))
    }
}
