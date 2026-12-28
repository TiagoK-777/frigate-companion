package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.LocalDate

class SettingsBackupTest {

    private fun sample() = SettingsBackup(
        createdAt = 1_700_000_000_000L,
        connection = ConnectionSettings(
            baseUrl = "https://frigate.exemplo.com",
            username = "tiago",
            password = "senha-super-secreta",
            rtspPort = 8554,
            rtspUsername = "rtsp",
            rtspPassword = "senha-rtsp-secreta",
            liveMode = LiveMode.SERVER,
            pinnedCertificate = "AB12CD",
            localUrl = "http://192.168.1.10:5000",
            localPinnedCertificate = "",
            usingLocal = true,
        ),
        notifications = NotificationSettings(
            enabled = true,
            alerts = false,
            detections = true,
            cameras = setOf("portao", "garagem"),
            labels = setOf("person"),
            zones = setOf("portao/entrada"),
            schedule = NotificationSchedule(List(7) { index -> index * 1234 }),
            cameraSchedules = mapOf("garagem" to NotificationSchedule.NEVER),
            cooldownMinutes = 5,
            showImage = false,
            pausedUntil = 9_999_999_999_999L,
            quickPauseMinutes = 30,
            homeSsids = setOf("MinhaCasa"),
            awayMode = AwayMode.SCHEDULE,
            awaySchedule = NotificationSchedule.weekdays(8, 18),
            awayDelayMinutes = 10,
            offlineCameras = false,
            offlineServer = true,
            highUsageAlerts = true,
            cpuLimit = 85,
            memLimit = 90,
            offlineDelayMinutes = 5,
        ),
        general = GeneralSettings(
            gridColumns = 2,
            gridLayout = GridLayout.NINE,
            gridFill = true,
            cameraOrder = listOf("portao", "garagem"),
            updateAutoCheck = false,
            updateChannel = UpdateChannel.BETA,
            language = "pt-BR",
        ),
    )

    @Test
    fun `ida e volta preserva os ajustes sem senhas e sem pausa`() {
        val original = sample()
        val json = SettingsBackupCodec.encode(original)

        assertFalse(json.contains("senha-super-secreta"))
        assertFalse(json.contains("senha-rtsp-secreta"))
        assertFalse(json.contains("password"))
        assertFalse(json.contains("pausedUntil"))

        val loaded = SettingsBackupCodec.decode(json)
        assertEquals(original.connection.copy(password = "", rtspPassword = "", usingLocal = false), loaded.connection)
        assertEquals(original.notifications.copy(pausedUntil = 0L), loaded.notifications)
        assertEquals(original.general, loaded.general)
        assertEquals(SettingsBackupCodec.FORMAT, loaded.format)
        assertEquals(SettingsBackupCodec.VERSION, loaded.version)
        assertEquals(original.createdAt, loaded.createdAt)
    }

    @Test
    fun `arquivo invalido devolve motivo especifico`() {
        val expected = mapOf(
            "isso nao e json" to BackupErrorReason.NOT_JSON,
            "{\"format\":\"${SettingsBackupCodec.FORMAT}\",\"version\":1,\"notifications\":{\"schedule\":{\"hours\":[1,2]}}}" to BackupErrorReason.NOT_JSON,
            "{}" to BackupErrorReason.WRONG_FORMAT,
            "{\"format\":\"outro.app\"}" to BackupErrorReason.WRONG_FORMAT,
            "{\"format\":\"${SettingsBackupCodec.FORMAT}\",\"version\":99}" to BackupErrorReason.UNSUPPORTED_VERSION,
            "{\"format\":\"${SettingsBackupCodec.FORMAT}\",\"version\":0}" to BackupErrorReason.UNSUPPORTED_VERSION,
        )
        for ((text, reason) in expected) {
            try {
                SettingsBackupCodec.decode(text)
                fail("Era esperado BackupException para: $text")
            } catch (e: BackupException) {
                assertEquals("entrada: $text", reason, e.reason)
            }
        }
    }

    @Test
    fun `chaves e enums desconhecidos de versao futura nao impedem importar`() {
        val base = SettingsBackupCodec.encode(sample())
        val future = base
            .replaceFirst("\"version\": 1", "\"version\": 1,\n  \"campoDoFuturo\": {\"x\": true}")
            .replaceFirst("\"liveMode\": \"SERVER\"", "\"liveMode\": \"MODO_FUTURO\"")

        val loaded = SettingsBackupCodec.decode(future)
        assertEquals(LiveMode.AUTO, loaded.connection.liveMode)
        assertEquals(sample().general, loaded.general)
    }

    @Test
    fun `valores fora da faixa sao corrigidos na importacao`() {
        val broken = SettingsBackup(
            connection = ConnectionSettings(baseUrl = " 192.168.1.5:5000 ", rtspPort = 99999),
            notifications = NotificationSettings(
                quickPauseMinutes = 0,
                cooldownMinutes = -10,
                offlineDelayMinutes = 0,
                cpuLimit = 500,
                memLimit = -1,
            ),
            general = GeneralSettings(gridColumns = 9, cameraOrder = listOf("a", "", "a", "b")),
        )
        val s = SettingsBackupCodec.decode(SettingsBackupCodec.encode(broken).replace("\"rtspPort\": 8554", "\"rtspPort\": 99999"))

        assertEquals(ConnectionSettings.DEFAULT_RTSP_PORT, s.connection.rtspPort)
        assertEquals("192.168.1.5:5000", s.connection.baseUrl)
        assertEquals(1, s.notifications.quickPauseMinutes)
        assertEquals(0, s.notifications.cooldownMinutes)
        assertEquals(1, s.notifications.offlineDelayMinutes)
        assertEquals(100, s.notifications.cpuLimit)
        assertEquals(1, s.notifications.memLimit)
        assertEquals(2, s.general.gridColumns)
        assertEquals(listOf("a", "b"), s.general.cameraOrder)
    }

    @Test
    fun `senhas deste aparelho so sao mantidas para o mesmo servidor`() {
        val current = ConnectionSettings(
            baseUrl = "https://frigate.exemplo.com",
            username = "tiago",
            password = "atual",
            rtspPassword = "atual-rtsp",
        )
        val sameServer = sample().copy(connection = sample().connection.copy(baseUrl = "https://frigate.exemplo.com/"))
        val mergedSame = sameServer.mergedConnection(current)
        assertEquals("atual", mergedSame.password)
        assertEquals("atual-rtsp", mergedSame.rtspPassword)
        assertFalse(mergedSame.usingLocal)

        val otherServer = sample()
        assertEquals("https://frigate.exemplo.com", otherServer.connection.baseUrl)
        val mergedOther = otherServer.copy(connection = otherServer.connection.copy(baseUrl = "http://outro:5000"))
            .mergedConnection(current)
        assertEquals("", mergedOther.password)
        assertEquals("", mergedOther.rtspPassword)
    }

    @Test
    fun `leitura da entrada limita o tamanho do arquivo`() {
        val small = SettingsBackupCodec.encode(sample()).toByteArray()
        assertEquals(sample().connection.baseUrl, SettingsBackupCodec.decode(ByteArrayInputStream(small)).connection.baseUrl)

        val huge = ByteArray(SettingsBackupCodec.MAX_BYTES + 1)
        try {
            SettingsBackupCodec.decode(ByteArrayInputStream(huge))
            fail("Arquivo maior que o limite deveria ser recusado")
        } catch (e: BackupException) {
            assertEquals(BackupErrorReason.TOO_LARGE, e.reason)
        }
    }

    @Test
    fun `nome do arquivo de backup traz a data`() {
        assertEquals("frigate-companion-settings-2026-12-28.json", SettingsBackupCodec.fileName(LocalDate.of(2026, 12, 28)))
    }
}
