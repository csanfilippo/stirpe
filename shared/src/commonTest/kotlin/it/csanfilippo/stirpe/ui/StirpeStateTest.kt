package it.csanfilippo.stirpe.ui

import it.csanfilippo.stirpe.gedcom.LoadProblem
import it.csanfilippo.stirpe.gedcom.LoadReport
import it.csanfilippo.stirpe.layout.ChartLayout
import it.csanfilippo.stirpe.layout.TreeSketches
import it.csanfilippo.stirpe.layout.focusedTree
import it.csanfilippo.stirpe.model.IndividualXref
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StirpeStateTest {

    private val cleanReport = LoadReport("UTF-8", "5.5.1", emptyList(), emptyList())
    private val document = Document("russo.ged", TreeSketches.remarriage, cleanReport)

    private fun i(xref: String) = IndividualXref(xref)

    /** A state showing [document] in a view of 1000 by 600 pixels, at [density] pixels per density-independent one. */
    private fun showing(document: Document = this.document, density: Float = 1f) = StirpeState().apply {
        viewSized(1000f, 600f, density)
        opened(document)
    }

    @Test
    fun namesTheOpenFileInTheWindowTitle() {
        val state = StirpeState()
        assertEquals("Stirpe", state.windowTitle)
        state.opened(document)
        assertEquals("russo.ged – Stirpe", state.windowTitle)
    }

    @Test
    fun fitsTheChartOnceTheViewHasASize() {
        val state = StirpeState()
        state.opened(document)
        assertEquals(Viewport(), state.viewport)
        state.viewSized(1000f, 600f, 1f)
        assertEquals(Viewport.fit(document.layout.width, document.layout.height, 1000f, 600f, 1f), state.viewport)
    }

    @Test
    fun opensTheReportOnlyWhenItHasSomethingToSay() {
        assertFalse(showing().reportVisible)
        val problem = cleanReport.copy(problems = listOf(LoadProblem(12, "Something odd")))
        val state = showing(Document("odd.ged", TreeSketches.remarriage, problem))
        assertTrue(state.reportVisible)
        state.hideReport()
        assertFalse(state.reportVisible)
        state.showReport()
        assertTrue(state.reportVisible)
    }

    @Test
    fun openingAnotherFileClearsTheSelectionAndTheSearch() {
        val state = showing()
        state.search("russo")
        state.select(i("p1"))
        state.opened(Document("other.ged", TreeSketches.nuclearFamily, cleanReport))
        assertNull(state.selected)
        assertEquals("", state.query)
        assertEquals(emptyList(), state.matches)
    }

    @Test
    fun selectsTheCardUnderAPointAndNobodyElsewhere() {
        val state = showing()
        val card = document.layout.card(i("a"))!!
        state.tapAt(state.viewport.toScreenX(card.centerX), state.viewport.toScreenY(card.centerY))
        assertEquals(i("a"), state.selected)
        state.tapAt(1f, 1f)
        assertNull(state.selected)
    }

    @Test
    fun findsByNameAndShowsEachMatchInTurn() {
        val state = showing()
        state.search("russo")
        val expected = document.names.find("russo")
        assertTrue(expected.size > 2)
        assertEquals(expected, state.matches)
        assertEquals(expected.toSet(), state.matchSet)
        assertEquals(0, state.matchIndex)
        assertEquals(expected[0], state.selected)
        assertCentred(state, expected[0])
        assertTrue(state.zoomPercent >= 80, "Zoomed to read: ${state.zoomPercent}%")

        state.nextMatch()
        assertEquals(expected[1], state.currentMatch)
        assertEquals(expected[1], state.selected)
        assertCentred(state, expected[1])

        state.previousMatch()
        state.previousMatch()
        assertEquals(expected.last(), state.currentMatch, "Going back from the first wraps to the last")

        state.search("")
        assertEquals(emptyList(), state.matches)
        assertEquals(-1, state.matchIndex)
        assertNull(state.currentMatch)
    }

    @Test
    fun aSearchWithoutMatchesLeavesTheViewAlone() {
        val state = showing()
        val before = state.viewport
        state.search("nobody")
        assertEquals(emptyList(), state.matches)
        assertEquals(before, state.viewport)
        state.nextMatch()
        assertEquals(before, state.viewport)
    }

    @Test
    fun showingARelativeCentresTheirCard() {
        val state = showing()
        state.show(i("c3"))
        assertEquals(i("c3"), state.selected)
        assertCentred(state, i("c3"))
    }

    @Test
    fun zoomsAroundTheMiddleOfTheView() {
        val state = showing()
        state.fit()
        val fitted = state.viewport
        state.zoomIn()
        assertEquals(fitted.scale * StirpeState.ZOOM_STEP, state.viewport.scale, 0.0001f)
        assertEquals(fitted.toChartX(500f), state.viewport.toChartX(500f), 0.01f)
        state.zoomOut()
        assertEquals(fitted.scale, state.viewport.scale, 0.0001f)
        state.fit()
        assertEquals(fitted, state.viewport)
    }

    @Test
    fun countsZoomInDensityIndependentPixels() {
        val state = showing(density = 2f)
        state.show(i("a"))
        repeat(20) { state.zoomIn() }
        assertEquals(400, state.zoomPercent, "The most zoom is 400% at any density")
        assertEquals(8f, state.viewport.scale)
    }

    @Test
    fun focusingChartsOnlyThePartAroundTheIndividual() {
        val state = showing()
        state.focusOn(i("a"))
        assertEquals(i("a"), state.focus)
        assertEquals(i("a"), state.selected)
        val part = focusedTree(document.tree, i("a"), StirpeState.DEFAULT_GENERATIONS)
        assertEquals(ChartLayout.of(part).cards, state.chart.cards)
        assertTrue(state.chart.cards.size < document.layout.cards.size, "The aunt is left out")

        state.showWholeTree()
        assertNull(state.focus)
        assertEquals(document.layout, state.chart)
        assertEquals(i("a"), state.selected)
        assertCentred(state, i("a"))
    }

    @Test
    fun selectsFromTheFocusedChartWhenFocused() {
        val state = showing()
        state.focusOn(i("c1"))
        val card = state.chart.cards.first { it.individual != i("c1") }
        assertTrue(document.layout.card(card.individual) != card, "The focused chart places ${card.individual} elsewhere")
        state.tapAt(state.viewport.toScreenX(card.centerX), state.viewport.toScreenY(card.centerY))
        assertEquals(card.individual, state.selected)
    }

    @Test
    fun showingSomeoneLeftOutOfTheFocusedChartFocusesOnThem() {
        val state = showing()
        state.focusOn(i("c3"))
        val outside = document.tree.individuals.map { it.xref }.first { state.chart.card(it) == null }
        state.show(outside)
        assertEquals(outside, state.focus)
        assertEquals(outside, state.selected)
        assertTrue(state.chart.card(outside) != null)
    }

    @Test
    fun findingWhileFocusedStaysInTheFocusedChartIfSomeoneThereMatches() {
        val state = showing()
        state.focusOn(i("c4"))
        val chart = state.chart

        // Carla Conti comes first in the whole tree, but c4 is in the focused chart.
        state.search("c")
        assertEquals(i("w2"), state.matches.first())
        assertEquals(i("c4"), state.currentMatch)
        assertEquals(i("c4"), state.focus)
        assertEquals(chart, state.chart)

        // Nobody in the focused chart is called Carla, so the chart focuses on her.
        state.search("carla")
        assertEquals(i("w2"), state.focus)
        assertEquals(i("w2"), state.selected)
    }

    @Test
    fun changesTheGenerationsOfTheFocusedChart() {
        val state = showing()
        state.focusOn(i("a"))
        repeat(5) { state.fewerGenerations() }
        assertEquals(1, state.focusGenerations)
        val one = state.chart.cards.size
        state.moreGenerations()
        assertEquals(2, state.focusGenerations)
        assertTrue(state.chart.cards.size >= one)
        repeat(20) { state.moreGenerations() }
        assertEquals(StirpeState.MAX_GENERATIONS, state.focusGenerations)
        assertEquals(i("a"), state.focus)
    }

    @Test
    fun openingAnotherFileShowsItsWholeTree() {
        val state = showing()
        state.focusOn(i("a"))
        val other = Document("other.ged", TreeSketches.nuclearFamily, cleanReport)
        state.opened(other)
        assertNull(state.focus)
        assertEquals(other.layout, state.chart)
    }

    private fun assertCentred(state: StirpeState, xref: IndividualXref) {
        val card = state.chart.card(xref)!!
        assertEquals(500f, state.viewport.toScreenX(card.centerX), 0.5f)
        assertEquals(300f, state.viewport.toScreenY(card.centerY), 0.5f)
    }
}
