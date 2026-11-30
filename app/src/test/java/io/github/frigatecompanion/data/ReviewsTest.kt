package io.github.frigatecompanion.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewsTest {
    private fun parse(text: String) = ReviewSegment.parseList(Json.parseToJsonElement(text))

    @Test
    fun `lê item de revisão do Frigate`() {
        val items = parse(
            """
            [{"id": "1733.0-abc", "camera": "garagem", "start_time": 1733000000.5, "end_time": 1733000030.0,
              "has_been_reviewed": false, "severity": "detection",
              "thumb_path": "/media/frigate/clips/review/thumb-garagem-1733.0-abc.webp",
              "data": {"detections": ["e1", "e2"], "objects": ["person-verified", "car", "person"],
                       "sub_labels": [["João", 0.9]], "zones": ["portao"], "audio": [],
                       "significant_motion_areas": []}}]
            """,
        )
        val r = items.single()
        assertEquals("1733.0-abc", r.id)
        assertEquals(Severity.DETECTION, r.severity)
        assertFalse(r.reviewed)
        assertEquals(1733000030.0, r.endTime!!, 0.0)
        assertEquals(listOf("person", "car"), r.labels)
        assertEquals(listOf("João"), r.subLabels)
        assertEquals(listOf("e1", "e2"), r.detections)
    }

    @Test
    fun `aceita item em andamento, revisto como número e ignora inválidos`() {
        val items = parse(
            """
            [{"id": "a", "camera": "sala", "start_time": 10, "end_time": null, "has_been_reviewed": 1,
              "severity": "alert", "data": {"audio": ["speech"]}},
             {"camera": "sem_id", "start_time": 10}]
            """,
        )
        val r = items.single()
        assertNull(r.endTime)
        assertTrue(r.reviewed)
        assertEquals(Severity.ALERT, r.severity)
        assertEquals(listOf("speech"), r.labels)
    }

    @Test
    fun `resumo conta os não revistos das últimas 24 h`() {
        val summary = ReviewSummary.parse(
            Json.parseToJsonElement(
                """{"last24Hours": {"reviewed_alert": 2, "reviewed_detection": 5, "total_alert": 7,
                   "total_detection": 4}, "2026-11-29": {}}""",
            ),
        )!!
        assertEquals(5, summary.unreviewedAlerts)
        assertEquals(0, summary.unreviewedDetections)
        assertNull(ReviewSummary.parse(Json.parseToJsonElement("[]")))
    }
}
