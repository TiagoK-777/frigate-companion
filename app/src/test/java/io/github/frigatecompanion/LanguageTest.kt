package io.github.frigatecompanion

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageTest {
    @Test
    fun matchByLanguage() {
        assertEquals(AppLanguage.PORTUGUESE, Languages.match("pt-BR"))
        assertEquals(AppLanguage.PORTUGUESE, Languages.match("pt-PT"))
        assertEquals(AppLanguage.SPANISH, Languages.match("es-MX"))
        assertEquals(AppLanguage.ENGLISH, Languages.match("en-US,pt-BR"))
    }

    @Test
    fun emptyOrUnknownFollowsSystem() {
        assertEquals(AppLanguage.SYSTEM, Languages.match(null))
        assertEquals(AppLanguage.SYSTEM, Languages.match(""))
        assertEquals(AppLanguage.SYSTEM, Languages.match("de-DE"))
    }
}
