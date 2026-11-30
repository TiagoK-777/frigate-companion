package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Test

class RecordingsTest {

    @Test
    fun juntaSegmentosSeguidos() {
        val result = mergeRecordings(listOf(0.0 to 10.0, 10.0 to 20.0, 20.5 to 30.0))
        assertEquals(listOf(RecordingRange(0.0, 30.0)), result)
    }

    @Test
    fun separaQuandoHaFalha() {
        val result = mergeRecordings(listOf(0.0 to 10.0, 60.0 to 70.0))
        assertEquals(listOf(RecordingRange(0.0, 10.0), RecordingRange(60.0, 70.0)), result)
    }

    @Test
    fun aceitaForaDeOrdemESobrepostos() {
        val result = mergeRecordings(listOf(20.0 to 30.0, 0.0 to 12.0, 10.0 to 21.0))
        assertEquals(listOf(RecordingRange(0.0, 30.0)), result)
    }

    @Test
    fun ignoraSegmentosInvalidos() {
        assertEquals(emptyList<RecordingRange>(), mergeRecordings(listOf(5.0 to 5.0, 9.0 to 3.0)))
    }
}
