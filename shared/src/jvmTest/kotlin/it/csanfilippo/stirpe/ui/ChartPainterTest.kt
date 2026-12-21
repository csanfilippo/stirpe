package it.csanfilippo.stirpe.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import it.csanfilippo.stirpe.layout.ChartLayout
import it.csanfilippo.stirpe.layout.TreeSketches
import it.csanfilippo.stirpe.layout.randomTree
import it.csanfilippo.stirpe.model.IndividualXref
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.measureTime

class ChartPainterTest {

    private val colors = ChartColors.Light
    private val layout = ChartLayout.of(TreeSketches.nuclearFamily)
    private val viewport = Viewport(scale = 1f, offsetX = 20f, offsetY = 30f)

    private fun i(xref: String) = IndividualXref(xref)

    private class Picture(val painter: ChartPainter, width: Int, height: Int) {
        val bitmap = ImageBitmap(width, height)
        private val canvas = Canvas(bitmap)
        private val scope = CanvasDrawScope()
        private val size = Size(width.toFloat(), height.toFloat())

        fun draw(viewport: Viewport, selected: IndividualXref? = null, matches: Set<IndividualXref> = emptySet(), current: IndividualXref? = null) {
            scope.draw(Density(1f), LayoutDirection.Ltr, canvas, size) {
                drawRect(Color.White)
                painter.draw(this, viewport, selected, matches, current, ChartColors.Light)
            }
        }

        fun image(): BufferedImage = bitmap.toAwtImage()
    }

    private fun picture(layout: ChartLayout = this.layout, width: Int = 900, height: Int = 500) =
        Picture(ChartPainter(layout, TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr, 0)), width, height)

    /** The colour of the pixel that holds the point ([x], [y]). */
    private fun BufferedImage.at(x: Float, y: Float): Int = getRGB(floor(x).toInt(), floor(y).toInt())

    private fun assertColor(expected: Color, actual: Int, message: String) {
        val e = expected.toArgb()
        val close = listOf(16, 8, 0).all { shift -> abs((e shr shift and 0xFF) - (actual shr shift and 0xFF)) <= 12 }
        assertTrue(close, "$message: expected #%06X, was #%06X".format(e and 0xFFFFFF, actual and 0xFFFFFF))
    }

    @Test
    fun drawsEachCardWhereTheViewportPutsIt() {
        val picture = picture().apply { draw(viewport) }
        val image = picture.image()
        for ((xref, fill) in listOf("dad" to colors.maleFill, "mum" to colors.femaleFill)) {
            val card = layout.card(i(xref))!!
            // Bottom right, clear of the text.
            assertColor(fill, image.at(viewport.toScreenX(card.right - 12f), viewport.toScreenY(card.bottom - 6f)), "$xref's card")
            // The coloured stripe on the left says the sex.
            assertColor(if (xref == "dad") colors.male else colors.female, image.at(viewport.toScreenX(card.x + 2f), viewport.toScreenY(card.centerY)), "$xref's stripe")
        }
        // Outside the cards, the background.
        assertColor(Color.White, image.at(5f, 5f), "The background")
    }

    @Test
    fun drawsTheLinesBetweenTheCards() {
        val picture = picture().apply { draw(viewport) }
        val image = picture.image()
        // The vertical line from the couple down to the children's bus.
        val descent = layout.lines.first { it.child == null && it.points.size == 2 && it.points[0].x == it.points[1].x }
        val x = viewport.toScreenX(descent.points[0].x)
        // Just above the bus: higher up, the couple's label ("m. 1925") covers the line, and how far
        // down its box reaches depends on the platform's font.
        val y = viewport.toScreenY(descent.points[1].y - 6f)
        // The line is thinner than two pixels and smoothed, so its pixels mix its colour with the background's.
        val darkest = (-1..1).map { image.at(x + it, y) }.minBy { it and 0xFF }
        assertTrue(listOf(16, 8, 0).all { (darkest shr it and 0xFF) < 0xC0 }, "No line at the descent: #%06X".format(darkest and 0xFFFFFF))
    }

    @Test
    fun marksTheSelectedCardAndTheMatches() {
        val picture = picture().apply { draw(viewport, selected = i("c1"), matches = setOf(i("c2"), i("c3")), current = i("c3")) }
        val image = picture.image()
        fun border(xref: String): Int {
            val card = layout.card(i(xref))!!
            return image.at(viewport.toScreenX(card.centerX), viewport.toScreenY(card.y))
        }
        assertColor(colors.selection, border("c1"), "The selected card's border")
        assertColor(colors.match, border("c2"), "A match's border")
        assertColor(colors.currentMatch, border("c3"), "The current match's border")
        val c2 = layout.card(i("c2"))!!
        assertColor(colors.matchFill, image.at(viewport.toScreenX(c2.right - 12f), viewport.toScreenY(c2.bottom - 6f)), "A match's fill")
    }

    @Test
    fun drawsOnlyWhatIsInView() {
        val card = layout.card(i("c3"))!!
        // Scrolled so that only c3 is in view, at the top left.
        val scrolled = Viewport(scale = 1f, offsetX = 10f - card.x, offsetY = 10f - card.y)
        val picture = picture(width = 200, height = 100).apply { draw(scrolled) }
        assertColor(colors.unknownFill, picture.image().at(10f + 164f, 10f + 58f), "c3's card")
    }

    @Test
    fun measuresTheTextOfACrowdedViewOverAFewFrames() {
        val big = ChartLayout.of(randomTree(individuals = 2_000, seed = 7))
        val scale = 0.5f
        val (width, height) = 1600 to 1000
        // The most crowded view of the chart at a scale where text is drawn.
        fun inView(centerX: Float, centerY: Float) = big.cards.filter { card ->
            abs(card.centerX - centerX) < width / scale / 2 && abs(card.centerY - centerY) < height / scale / 2
        }
        val center = big.cards.maxBy { inView(it.centerX, it.centerY).size }
        val view = Viewport(scale, width / 2f - center.centerX * scale, height / 2f - center.centerY * scale)
        val visible = big.cards.count { card ->
            card.right >= view.toChartX(0f) && card.x <= view.toChartX(width.toFloat()) &&
                card.bottom >= view.toChartY(0f) && card.y <= view.toChartY(height.toFloat())
        }
        assertTrue(visible > 2 * ChartPainter.TEXT_PER_FRAME, "$visible cards in view")

        val picture = picture(big, width, height)
        val firstFrame = measureTime { picture.draw(view) }
        println("The first frame of $visible readable cards took $firstFrame")
        assertEquals(ChartPainter.TEXT_PER_FRAME, picture.painter.measuredCards)
        assertTrue(picture.painter.textPending)
        var frames = 1
        while (picture.painter.textPending && frames < 100) {
            picture.draw(view)
            frames++
        }
        assertEquals(visible, picture.painter.measuredCards, "Every card in view has its text")
        assertEquals((visible + ChartPainter.TEXT_PER_FRAME - 1) / ChartPainter.TEXT_PER_FRAME, frames)
        // Once measured, the text stays: the next frame measures nothing and has nothing left to do.
        picture.draw(view)
        assertTrue(!picture.painter.textPending)
    }

    @Test
    fun drawsALargeChartFittedToTheViewQuickly() {
        val big = ChartLayout.of(randomTree(individuals = 2_000, seed = 7))
        val picture = picture(big, width = 1280, height = 800)
        val fitted = Viewport.fit(big.width, big.height, 1280f, 800f, maxScale = 1f)
        repeat(10) { picture.draw(fitted.panBy(it.toFloat(), 0f)) }
        val took = measureTime { repeat(30) { picture.draw(fitted.panBy(it.toFloat(), it.toFloat())) } } / 30
        println("A frame of 2,000 individuals, fitted, takes $took without a GPU")
        // A guard against drawing becoming far slower; a frame at 60 frames a second has 16 ms.
        assertTrue(took.inWholeMilliseconds < 100, "A frame took $took")

        // At this size every card is a block of its sex's colour, and every block is drawn.
        picture.draw(fitted)
        val image = picture.image()
        val cards = big.cards.count { card ->
            image.at(fitted.toScreenX(card.centerX), fitted.toScreenY(card.centerY)) != Color.White.toArgb()
        }
        assertEquals(big.cards.size, cards)
    }
}
