package io.github.frigatecompanion.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Go2rtcStreamsTest {
    private fun parse(text: String) = parseGo2rtcStreams(Json.parseToJsonElement(text))

    @Test
    fun detectsBackchannel() {
        val streams = parse(
            """
            {
              "porta": {"producers": [{"url": "rtsp://cam", "medias": [
                "video, recvonly, H264", "audio, recvonly, PCMA/8000", "audio, sendonly, PCMA/8000"]}]},
              "garagem": {"producers": [{"url": "rtsp://cam2", "medias": [
                "video, recvonly, H264", "audio, recvonly, MPEG4-GENERIC/16000"]}]},
              "birdseye": {"producers": [{"url": "exec:ffmpeg"}]},
              "vazio": {"producers": null}
            }
            """,
        )
        assertEquals(setOf("porta", "garagem", "birdseye", "vazio"), streams.names)
        assertTrue(streams.supportsTalk("porta"))
        assertFalse(streams.supportsTalk("garagem"))
        assertFalse(streams.supportsTalk("birdseye"))
        assertFalse(streams.supportsTalk("vazio"))
        assertFalse(streams.supportsTalk("outra"))
    }

    @Test
    fun anyProducerCounts() {
        val streams = parse(
            """{"porta": {"producers": [
              {"medias": ["video, recvonly, H264"]},
              {"medias": ["audio, sendonly, PCMU/8000"]}]}}""",
        )
        assertTrue(streams.supportsTalk("porta"))
    }

    @Test
    fun unexpectedShapeMeansNoStreams() {
        val streams = parse("[]")
        assertEquals(emptySet<String>(), streams.names)
        assertFalse(streams.has("porta"))
    }
}
