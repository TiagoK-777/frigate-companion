package io.github.frigatecompanion.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import io.github.frigatecompanion.ui.components.ZoomState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ZoomTest {
    private val zoom = ZoomState().apply { size = IntSize(1000, 500) }

    @Test
    fun `mantem o ponto sob os dedos`() {
        zoom.transform(centroid = Offset(700f, 250f), pan = Offset.Zero, zoom = 2f)
        assertEquals(2f, zoom.scale, 0.001f)
        // O ponto a 200 px do centro iria para 400: a imagem recua 200.
        assertEquals(-200f, zoom.offset.x, 0.01f)
        assertEquals(0f, zoom.offset.y, 0.01f)
    }

    @Test
    fun `nao passa da borda`() {
        zoom.transform(Offset(500f, 250f), Offset(5000f, -5000f), 2f)
        assertEquals(500f, zoom.offset.x, 0.01f)
        assertEquals(-250f, zoom.offset.y, 0.01f)
    }

    @Test
    fun `volta ao normal ao afastar`() {
        zoom.transform(Offset(900f, 100f), Offset.Zero, 4f)
        zoom.transform(Offset(100f, 400f), Offset.Zero, 0.1f)
        assertFalse(zoom.isZoomed)
        assertEquals(0f, zoom.offset.getDistance(), 0.01f)
    }
}
