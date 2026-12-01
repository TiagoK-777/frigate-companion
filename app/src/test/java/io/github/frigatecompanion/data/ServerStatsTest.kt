package io.github.frigatecompanion.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ServerStatsTest {

    /** Formato do `/api/stats` do Frigate 0.18 (resumido). */
    private val stats018 = """
        {"cameras": {
           "frente": {"camera_fps": 5.0, "process_fps": 5.0, "skipped_fps": 0.0, "detection_fps": 1.9,
                      "detection_enabled": true, "connection_quality": "excellent", "reconnects_last_hour": 0},
           "garagem": {"camera_fps": 0.0, "process_fps": 0.0, "skipped_fps": 0.0, "detection_fps": 0.0,
                       "detection_enabled": false}},
         "detectors": {"coral1": {"inference_speed": 9.54, "detection_start": 0.0, "pid": 1, "temperature": 47.8,
                                  "cpu": "2.3", "mem": "0.3"}},
         "detection_fps": 17.5,
         "embeddings": {"image_embedding_speed": 153.44, "image_embedding": 0.0, "plate_recognition_speed": 44.96},
         "gpu_usages": {"amd-vaapi": {"vendor": "amd", "gpu": "3.33%", "mem": "20.79%"}},
         "cpu_usages": {"frigate.full_system": {"cpu": "16.6", "mem": "57.7"},
                        "30": {"cpu": "0.0", "mem": "0.0", "cmdline": "go2rtc"}},
         "service": {"uptime": 290054, "version": "0.18.2-cfa08c5", "latest_version": "0.18.3",
                     "storage": {"/media/frigate/recordings": {"total": 3682576.1, "used": 2079897.6, "free": 1602678.5},
                                 "/dev/shm": {"total": 512.0, "used": 329.0, "free": 183.0}},
                     "last_updated": 1796086851}}
    """

    @Test
    fun `lê as métricas do Frigate 0_18`() {
        val s = ServerStats.parse(Json.parseToJsonElement(stats018))!!
        assertEquals("0.18.2-cfa08c5", s.version)
        assertTrue(s.updateAvailable)
        assertEquals(290054L, s.uptimeSeconds)
        assertEquals(16.6, s.cpuPercent!!, 1e-9)
        assertEquals(57.7, s.memPercent!!, 1e-9)
        assertEquals(3.33, s.gpus.single().gpuPercent!!, 1e-9)
        val coral = s.detectors.single()
        assertEquals(9.54, coral.inferenceMs!!, 1e-9)
        assertEquals(47.8, coral.temperature!!, 1e-9)
        assertEquals(listOf("frente", "garagem"), s.cameras.map { it.name })
        assertEquals("excellent", s.cameras[0].connectionQuality)
        assertTrue(s.cameras[1].offline)
        assertFalse(s.cameras[1].detectionEnabled)
        assertEquals(2, s.storage.size)
        assertEquals(329.0 / 512.0, s.storage[1].fraction.toDouble(), 1e-6)
        assertEquals(setOf("image_embedding", "plate_recognition"), s.enrichments.keys)
    }

    @Test
    fun `servidor antigo sem campos novos`() {
        val s = ServerStats.parse(
            Json.parseToJsonElement(
                """{"cameras": {"sala": {"camera_fps": 5.0, "process_fps": 5.0, "skipped_fps": 0, "detection_fps": 0}},
                   "detectors": {"cpu": {"inference_speed": 80.1}},
                   "service": {"uptime": 10, "version": "0.14.1", "latest_version": "disabled"}}""",
            ),
        )!!
        assertFalse(s.updateAvailable)
        assertNull(s.cameras.single().connectionQuality)
        assertNull(s.cpuPercent)
        assertTrue(s.gpus.isEmpty() && s.enrichments.isEmpty() && s.storage.isEmpty())
    }

    @Test
    fun `histórico de inferência por detector`() {
        val h = ServerStats.parseInferenceHistory(
            Json.parseToJsonElement(
                """[{"detectors": {"coral1": {"inference_speed": 9.5}}, "service": {}},
                    {"detectors": {"coral1": {"inference_speed": 10.1}}, "service": {}}]""",
            ),
        )
        assertEquals(listOf(9.5, 10.1), h["coral1"])
    }

    @Test
    fun `espaço das gravações por câmera`() {
        val m = parseCameraStorage(
            Json.parseToJsonElement("""{"frente": {"usage": 253736.58, "bandwidth": 1382.53, "usage_percent": 6.8}}"""),
        )
        assertEquals(253736.58, m["frente"]!!.usageMb, 1e-9)
    }

    @Test
    fun `compara versões e formata tamanhos e tempo ligado`() {
        assertTrue(compareVersions("0.18.3", "0.18.2") > 0)
        assertTrue(compareVersions("0.9.0", "0.18.0") < 0)
        assertEquals(0, compareVersions("0.18", "0.18.0"))
        val br = Locale.forLanguageTag("pt-BR")
        assertEquals("1,98 TB", formatMegabytes(2079897.6, br))
        assertEquals("1,4 GB", formatMegabytes(1382.53, br))
        assertEquals("329 MB", formatMegabytes(329.0, br))
        assertEquals("3 d 8 h", formatUptime(290054))
        assertEquals("1 h 6 min", formatUptime(4000))
        assertEquals("5 min", formatUptime(300))
    }
}
