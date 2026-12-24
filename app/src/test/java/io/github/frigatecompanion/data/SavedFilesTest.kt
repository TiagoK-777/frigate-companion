package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class SavedFilesTest {
    private val zone = ZoneId.of("America/Sao_Paulo")

    private fun file(id: Long, time: String, video: Boolean = false) = SavedFile(
        id = id, uri = null, name = "$id", mimeType = "", isVideo = video,
        savedAt = LocalDateTime.parse(time).atZone(zone).toEpochSecond(),
        sizeBytes = 1, durationMs = 0, width = 0, height = 0,
    )

    @Test
    fun `agrupa pelo dia local, do mais novo para o mais antigo`() {
        // 23:30 em São Paulo já é o dia seguinte em UTC.
        val files = listOf(
            file(1, "2026-12-22T08:00:00"),
            file(2, "2026-12-23T00:10:00", video = true),
            file(3, "2026-12-22T23:30:00"),
            file(4, "2026-12-23T00:10:00"),
        )
        val days = files.byDay(zone)
        assertEquals(listOf(LocalDate.of(2026, 12, 23), LocalDate.of(2026, 12, 22)), days.map { it.first })
        assertEquals(listOf(listOf(4L, 2L), listOf(3L, 1L)), days.map { (_, f) -> f.map { it.id } })
    }

    @Test
    fun `filtra fotos e vídeos`() {
        val files = listOf(file(1, "2026-12-22T08:00:00"), file(2, "2026-12-22T09:00:00", video = true))
        assertEquals(2, files.ofType(SavedFileType.ALL).size)
        assertEquals(listOf(1L), files.ofType(SavedFileType.PHOTOS).map { it.id })
        assertEquals(listOf(2L), files.ofType(SavedFileType.VIDEOS).map { it.id })
    }
}
