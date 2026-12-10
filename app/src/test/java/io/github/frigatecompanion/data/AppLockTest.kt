package io.github.frigatecompanion.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {
    @Test
    fun immediateTimeoutAlwaysRelocks() {
        assertTrue(shouldRelock(0, 0))
        assertTrue(shouldRelock(500, 0))
    }

    @Test
    fun relocksOnlyAfterTimeout() {
        assertFalse(shouldRelock(59_999, 60))
        assertTrue(shouldRelock(60_000, 60))
        assertTrue(shouldRelock(10 * 60_000, 5 * 60))
    }

    @Test
    fun timeoutOptionsIncludeDefault() {
        assertTrue(AppLockPrefs.DEFAULT_TIMEOUT in AppLockPrefs.TIMEOUT_OPTIONS)
    }
}
