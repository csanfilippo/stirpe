package it.csanfilippo.stirpe.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ViewportTest {

    @Test
    fun convertsBetweenChartAndScreen() {
        val viewport = Viewport(scale = 2f, offsetX = 10f, offsetY = -20f)
        assertEquals(30f, viewport.toScreenX(10f))
        assertEquals(20f, viewport.toScreenY(20f))
        assertEquals(10f, viewport.toChartX(30f))
        assertEquals(20f, viewport.toChartY(20f))
    }

    @Test
    fun pansByScreenPixels() {
        assertEquals(Viewport(2f, 15f, 5f), Viewport(2f, 10f, 10f).panBy(5f, -5f))
    }

    @Test
    fun zoomingKeepsThePointUnderThePointerInPlace() {
        val before = Viewport(scale = 0.5f, offsetX = 40f, offsetY = 30f)
        val after = before.zoomAt(1.5f, 300f, 200f, minScale = 0.1f, maxScale = 4f)
        assertEquals(0.75f, after.scale)
        assertEquals(before.toChartX(300f), after.toChartX(300f), 0.001f)
        assertEquals(before.toChartY(200f), after.toChartY(200f), 0.001f)
    }

    @Test
    fun zoomStaysWithinItsLimits() {
        assertEquals(4f, Viewport(3f).zoomAt(2f, 0f, 0f, 0.1f, 4f).scale)
        assertEquals(0.1f, Viewport(0.15f).zoomAt(0.5f, 0f, 0f, 0.1f, 4f).scale)
        // A chart fitted below the least zoom can be zoomed in, but not further out.
        assertEquals(0.01f, Viewport(0.01f).zoomAt(0.5f, 0f, 0f, 0.1f, 4f).scale)
        assertEquals(0.02f, Viewport(0.01f).zoomAt(2f, 0f, 0f, 0.1f, 4f).scale)
    }

    @Test
    fun fitsTheWholeChartInTheMiddleOfTheView() {
        // Wider than the view: the width decides.
        val wide = Viewport.fit(chartWidth = 2000f, chartHeight = 400f, width = 1048f, height = 800f, maxScale = 1f)
        assertEquals(0.5f, wide.scale)
        assertEquals(Viewport.MARGIN, wide.toScreenX(0f))
        assertEquals(1048f - Viewport.MARGIN, wide.toScreenX(2000f))
        assertEquals(400f, (wide.toScreenY(0f) + wide.toScreenY(400f)) / 2)

        // Smaller than the view: never enlarged past the most it may be.
        val small = Viewport.fit(chartWidth = 300f, chartHeight = 100f, width = 1000f, height = 800f, maxScale = 1.5f)
        assertEquals(1.5f, small.scale)
        assertEquals(500f, (small.toScreenX(0f) + small.toScreenX(300f)) / 2)
    }

    @Test
    fun fitsAnEmptyChartWithoutDividingByZero() {
        assertEquals(1f, Viewport.fit(0f, 0f, 800f, 600f, maxScale = 1f).scale)
        val scale = Viewport.fit(100f, 100f, width = 0f, height = 0f, maxScale = 1f).scale
        assertTrue(scale > 0f && scale.isFinite(), "$scale")
    }

    @Test
    fun centringZoomsInToReadButKeepsALargerZoom() {
        val far = Viewport(scale = 0.1f).centeredOn(500f, 300f, width = 800f, height = 600f, minScale = 0.8f, maxScale = 4f)
        assertEquals(0.8f, far.scale)
        assertEquals(400f, far.toScreenX(500f))
        assertEquals(300f, far.toScreenY(300f))

        val near = Viewport(scale = 2f).centeredOn(500f, 300f, width = 800f, height = 600f, minScale = 0.8f, maxScale = 4f)
        assertEquals(2f, near.scale)
        assertEquals(400f, near.toScreenX(500f))
    }
}
