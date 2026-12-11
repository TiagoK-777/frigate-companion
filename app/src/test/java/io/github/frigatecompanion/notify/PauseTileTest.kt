package io.github.frigatecompanion.notify

import io.github.frigatecompanion.data.NotificationSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class PauseTileTest {
    private val now = 1_000_000L

    @Test
    fun activePausesForOneHour() {
        assertEquals(now + 60 * 60_000L, nextPause(NotificationSettings(pausedUntil = 0), now))
        // Pausa que já venceu conta como ativa.
        assertEquals(now + 60 * 60_000L, nextPause(NotificationSettings(pausedUntil = now - 1), now))
    }

    @Test
    fun pausedResumes() {
        assertEquals(0L, nextPause(NotificationSettings(pausedUntil = now + 5_000), now))
    }

    @Test
    fun usesConfiguredQuickPause() {
        assertEquals(now + 15 * 60_000L, nextPause(NotificationSettings(quickPauseMinutes = 15), now))
        assertEquals(now + 480 * 60_000L, nextPause(NotificationSettings(quickPauseMinutes = 480), now))
    }

    @Test
    fun formatsDurations() {
        assertEquals("30 min", io.github.frigatecompanion.data.formatDuration(30))
        assertEquals("2 h", io.github.frigatecompanion.data.formatDuration(120))
        assertEquals("1 h 30 min", io.github.frigatecompanion.data.formatDuration(90))
    }
}
