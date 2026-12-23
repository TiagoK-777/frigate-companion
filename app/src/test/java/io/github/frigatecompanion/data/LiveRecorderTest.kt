package io.github.frigatecompanion.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveRecorderTest {
    @Test
    fun `inicio vem do id do evento`() {
        assertEquals(1798044768.94522, manualEventStart("1798044768.94522-v5yodo")!!, 0.0001)
        assertNull(manualEventStart("abc-123"))
        assertNull(manualEventStart(""))
    }

    @Test
    fun `trechos parados so ficam com retencao all ou gravacao continua`() {
        fun keeps(text: String) = keepsStillRecording(Json.parseToJsonElement(text).jsonObject)
        val motion = """"alerts":{"retain":{"days":60.0,"mode":"motion"}}"""
        assertFalse(keepsStillRecording(null))
        assertFalse(keeps("""{"continuous":{"days":0.0},$motion}"""))
        assertFalse(keeps("""{"retain":{"days":0,"mode":"all"},$motion}"""))
        assertTrue(keeps("""{"continuous":{"days":3.0},$motion}"""))
        assertTrue(keeps("""{"retain":{"days":3,"mode":"all"},$motion}"""))
        assertTrue(keeps("""{"alerts":{"retain":{"days":60.0,"mode":"all"}}}"""))
    }
}
