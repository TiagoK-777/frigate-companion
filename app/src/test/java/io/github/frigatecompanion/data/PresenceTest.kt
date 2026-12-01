package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class PresenceTest {
    private val home = setOf("Casa", "Casa 5G")
    private val min = 60_000L

    @Test
    fun `lê o SSID como o Android devolve`() {
        assertEquals(WifiState.Connected("Casa"), WifiState.fromSsid("\"Casa\""))
        assertEquals(WifiState.Connected("Casa"), WifiState.fromSsid("Casa"))
        assertEquals(WifiState.Unreadable, WifiState.fromSsid("<unknown ssid>"))
        assertEquals(WifiState.Unreadable, WifiState.fromSsid(null))
    }

    @Test
    fun `chega em casa na hora e só sai depois do atraso`() {
        val t = PresenceTracker(awayDelayMillis = 3 * min)
        assertEquals(Presence.AWAY, t.update(WifiState.NotConnected, home, 0))
        assertEquals(Presence.HOME, t.update(WifiState.Connected("Casa 5G"), home, 1 * min))
        // Caiu o Wi-Fi: continua em casa até confirmar.
        assertEquals(Presence.HOME, t.update(WifiState.NotConnected, home, 2 * min))
        assertEquals(5 * min, t.recheckAt())
        assertEquals(Presence.HOME, t.update(WifiState.NotConnected, home, 4 * min))
        assertEquals(Presence.AWAY, t.update(WifiState.NotConnected, home, 5 * min))
        assertNull(t.recheckAt())
    }

    @Test
    fun `voltar antes do atraso cancela a saída`() {
        val t = PresenceTracker(awayDelayMillis = 3 * min)
        t.update(WifiState.Connected("Casa"), home, 0)
        t.update(WifiState.Connected("Vizinho"), home, 1 * min)
        assertEquals(Presence.HOME, t.update(WifiState.Connected("Casa"), home, 2 * min))
        assertNull(t.recheckAt())
        // A contagem recomeça na próxima saída.
        assertEquals(Presence.HOME, t.update(WifiState.Unreadable, home, 4 * min))
        assertEquals(Presence.HOME, t.update(WifiState.Unreadable, home, 6 * min))
        assertEquals(Presence.AWAY, t.update(WifiState.Unreadable, home, 7 * min))
    }

    @Test
    fun `atraso zero sai na hora e o atraso pode mudar no meio`() {
        val t = PresenceTracker(awayDelayMillis = 0)
        t.update(WifiState.Connected("Casa"), home, 0)
        assertEquals(Presence.AWAY, t.update(WifiState.NotConnected, home, 1))

        t.awayDelayMillis = 10 * min
        t.update(WifiState.Connected("Casa"), home, 0)
        assertEquals(Presence.HOME, t.update(WifiState.NotConnected, home, 1 * min))
        // Usuário reduz o tempo para 2 min: a saída é confirmada na próxima conferência.
        t.awayDelayMillis = 2 * min
        assertEquals(3 * min, t.recheckAt())
        assertEquals(Presence.AWAY, t.update(WifiState.NotConnected, home, 3 * min))
    }

    @Test
    fun `nome escondido ou sem Wi-Fi conta como fora`() {
        val t = PresenceTracker()
        assertEquals(Presence.AWAY, t.update(WifiState.Unreadable, home, 0))
        assertEquals(Presence.AWAY, t.update(WifiState.Connected("Casa"), emptySet(), 0))
    }

    @Test
    fun `fora de casa troca só o horário`() {
        // Segunda-feira às 3h: fora do horário padrão (8h às 18h) e sem agenda própria.
        val night = LocalDateTime.of(2026, 11, 30, 3, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val review = ReviewMessage(
            type = "new", id = "r1", camera = "garagem", severity = ReviewMessage.ALERT, startTime = 0.0,
            objects = listOf("person"), subLabels = emptyList(), zones = emptyList(), detections = listOf("e1"),
            thumbPath = null,
        )
        val base = NotificationSettings(
            enabled = true,
            schedule = NotificationSchedule.everyDay(8, 18),
            cameraSchedules = mapOf("garagem" to NotificationSchedule.NEVER),
            homeSsids = home,
        )
        fun accepts(s: NotificationSettings, p: Presence) = s.forPresence(p).accepts(review, night, ZoneOffset.UTC)

        assertEquals(false, accepts(base, Presence.HOME))
        assertEquals(true, accepts(base.copy(awayMode = AwayMode.ALWAYS), Presence.AWAY))
        assertEquals(false, accepts(base.copy(awayMode = AwayMode.SAME), Presence.AWAY))
        assertEquals(true, accepts(base.copy(awayMode = AwayMode.SCHEDULE, awaySchedule = NotificationSchedule.everyDay(0, 6)), Presence.AWAY))
        assertEquals(false, accepts(base.copy(awayMode = AwayMode.SCHEDULE, awaySchedule = NotificationSchedule.everyDay(8, 18)), Presence.AWAY))
        // Filtros continuam: câmera fora da lista não avisa nem fora de casa.
        assertEquals(false, accepts(base.copy(cameras = setOf("sala")), Presence.AWAY))
        // Modo desligado (sem redes de casa): fica como está.
        val off = base.copy(homeSsids = emptySet())
        assertSame(off, off.forPresence(Presence.AWAY))
    }
}
