package io.github.frigatecompanion.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraOrderTest {
    private fun names(cameras: List<Camera>) = cameras.map { it.name }

    @Test
    fun `sem ordem salva mantém a do Frigate`() {
        val cameras = listOf("a", "b", "c").map(::camera)
        assertEquals(listOf("a", "b", "c"), names(applyCameraOrder(cameras, emptyList())))
    }

    @Test
    fun `segue a ordem salva, novas no fim e nomes antigos ignorados`() {
        val cameras = listOf("a", "b", "c", "d").map(::camera)
        val order = listOf("c", "removida", "a")
        assertEquals(listOf("c", "a", "b", "d"), names(applyCameraOrder(cameras, order)))
    }
}

private fun camera(name: String) = Camera(
    name = name,
    enabled = true,
    streams = emptyMap(),
    width = 1920,
    height = 1080,
    trackedObjects = emptyList(),
    order = 0,
)
