package com.numan.wcmp.feature.activity

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import org.junit.Assert.assertEquals
import org.junit.Test

class ZoomTest {

    private val screen = Size(1000f, 2000f)
    private val photo = Size(300f, 400f)

    private fun Zoom.move(factor: Float, point: Offset = screen.center, drag: Offset = Offset.Zero) =
        by(factor, point, drag, screen, photo)

    @Test
    fun `never smaller than the screen or bigger than the limit`() {
        assertEquals(1f, Zoom().move(0.2f).scale)
        assertEquals(Zoom.MAX, Zoom().move(100f).scale)
    }

    @Test
    fun `a photo that is not zoomed cannot be dragged away`() {
        assertCentred(Zoom().move(1f, drag = Offset(400f, -300f)))
    }

    @Test
    fun `dragging stops at the edge of the photo`() {
        // At 2x the photo is 2000 wide and 2667 high on a 1000 by 2000 screen
        val zoom = Zoom().move(2f).move(1f, drag = Offset(9000f, -9000f))
        assertEquals(500f, zoom.offset.x, 0.5f)
        assertEquals(-333.3f, zoom.offset.y, 0.5f)
    }

    @Test
    fun `what is under the finger stays under it`() {
        val finger = Offset(700f, 1100f)
        val zoom = Zoom().move(2f, point = finger)
        // Where the spot that was under the finger is drawn now
        val spot = (finger - screen.center) * zoom.scale + zoom.offset + screen.center
        assertEquals(finger.x, spot.x, 0.5f)
        assertEquals(finger.y, spot.y, 0.5f)
    }

    @Test
    fun `zooming out brings it back to the middle`() {
        assertCentred(Zoom().move(3f, point = Offset(900f, 300f)).move(0.01f))
    }

    private fun assertCentred(zoom: Zoom) {
        assertEquals(1f, zoom.scale)
        assertEquals(0f, zoom.offset.getDistance(), 0.01f)
    }
}
