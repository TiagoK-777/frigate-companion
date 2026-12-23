package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class SearchFiltersTest {
    private val zone = ZoneId.of("America/Sao_Paulo")
    private fun params(f: SearchFilters) = f.queryParameters(Instant.ofEpochSecond(1_000_000), zone).toMap()

    @Test
    fun `sem filtro nao manda nada`() {
        assertTrue(params(SearchFilters()).isEmpty())
        assertFalse(SearchFilters(cameras = setOf("a")).hasMore)
        assertTrue(SearchFilters(hasClip = false).hasMore)
    }

    @Test
    fun `datas incluem o ultimo dia inteiro e valem no lugar do periodo`() {
        val day = LocalDate.of(2026, 12, 23)
        val p = params(SearchFilters(dates = DateRange(day, day), period = SearchPeriod.DAY))
        assertEquals("1797994800.000", p["after"])
        assertEquals("1798081200.000", p["before"])
    }

    @Test
    fun `periodo conta a partir de agora`() {
        assertEquals("913600.000", params(SearchFilters(period = SearchPeriod.DAY))["after"])
    }

    @Test
    fun `horario passa da meia-noite e 23h59 vira o fim do dia`() {
        val night = params(SearchFilters(time = TimeRange(LocalTime.of(22, 0), LocalTime.of(5, 0))))
        assertEquals("22:00,05:00", night["time_range"])
        assertEquals("America/Sao_Paulo", night["timezone"])
        val evening = params(SearchFilters(time = TimeRange(LocalTime.of(18, 30), LocalTime.of(23, 59))))
        assertEquals("18:30,24:00", evening["time_range"])
    }

    @Test
    fun `faixas so mandam o lado alterado`() {
        val p = params(SearchFilters(score = 80..100, speed = 1..60, hasSnapshot = true, hasClip = false, sort = SearchSort.OLDEST))
        assertEquals(
            mapOf("min_score" to "0.8", "max_speed" to "60", "has_snapshot" to "1", "has_clip" to "0", "sort" to "date_asc"),
            p,
        )
    }
}
