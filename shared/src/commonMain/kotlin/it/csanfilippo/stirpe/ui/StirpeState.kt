package it.csanfilippo.stirpe.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import it.csanfilippo.stirpe.layout.ChartLayout
import it.csanfilippo.stirpe.layout.focusedTree
import it.csanfilippo.stirpe.model.IndividualXref
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * What the window shows: the open document, the chart of the whole tree or of the part around one
 * individual, the selected individual, the search, and the part of the chart in view. Screen sizes
 * are in pixels; [viewSized] says how many pixels make a density-independent one, so that 100% zoom
 * looks the same on every screen.
 */
@Stable
class StirpeState {
    var document: Document? by mutableStateOf(null)
        private set

    /** The name of the file being opened, while it is. */
    var opening: String? by mutableStateOf(null)
        private set

    /** Why the last file could not be opened, until the user dismisses it. */
    var error: String? by mutableStateOf(null)
        private set

    var reportVisible: Boolean by mutableStateOf(false)
        private set

    /** The individual the chart is focused on, or `null` when it shows the whole tree. */
    var focus: IndividualXref? by mutableStateOf(null)
        private set

    /** How many generations of ancestors, and of descendants, the focused chart shows. */
    var focusGenerations: Int by mutableStateOf(DEFAULT_GENERATIONS)
        private set

    /** The chart in view: of the whole tree, or of the part around [focus]. */
    var chart: ChartLayout by mutableStateOf(ChartLayout.EMPTY)
        private set

    var selected: IndividualXref? by mutableStateOf(null)
        private set

    var query: String by mutableStateOf("")
        private set

    /** The individuals the [query] finds, in the order the chart is read. */
    var matches: List<IndividualXref> by mutableStateOf(emptyList())
        private set

    var matchSet: Set<IndividualXref> by mutableStateOf(emptySet())
        private set

    /** The index in [matches] of the match in view, or -1. */
    var matchIndex: Int by mutableStateOf(-1)
        private set

    var viewport: Viewport by mutableStateOf(Viewport())
        private set

    private var viewWidth = 0f
    private var viewHeight = 0f
    private var density = 1f
    private var fitWhenSized = false

    val windowTitle: String
        get() = document?.let { "${it.fileName} – Stirpe" } ?: "Stirpe"

    val currentMatch: IndividualXref?
        get() = matches.getOrNull(matchIndex)

    /** The zoom as a percentage: at 100% a card is as large as its layout says, in density-independent pixels. */
    val zoomPercent: Int
        get() = (viewport.scale / density * 100).roundToInt()

    // Opening

    /** Reads, lays out and shows the file at [path]; on failure, says why in [error]. */
    suspend fun open(path: String, files: GedcomFiles) {
        val fileName = fileNameOf(path)
        opening = fileName
        error = null
        try {
            val bytes = files.read(path)
            opened(withContext(Dispatchers.Default) { Document.read(fileName, bytes) })
        } catch (cancelled: CancellationException) {
            opening = null
            throw cancelled
        } catch (failure: Exception) {
            opening = null
            error = "Stirpe could not open $fileName. ${failure.message ?: failure::class.simpleName.orEmpty()}".trim()
        }
    }

    /** Shows [document] in place of the one open, and its load report if it has anything to say. */
    fun opened(document: Document) {
        this.document = document
        opening = null
        focus = null
        chart = document.layout
        selected = null
        search("")
        reportVisible = document.hasReportDetails
        fit()
    }

    fun dismissError() {
        error = null
    }

    fun showReport() {
        reportVisible = document != null
    }

    fun hideReport() {
        reportVisible = false
    }

    // The view

    /** The chart's view is [width] by [height] pixels, with [density] pixels to a density-independent one. */
    fun viewSized(width: Float, height: Float, density: Float) {
        viewWidth = width
        viewHeight = height
        this.density = density
        if (fitWhenSized && width > 0f && height > 0f) fit()
    }

    /** Shows the whole chart, at no more than 100%. */
    fun fit() {
        if (document == null) return
        if (viewWidth <= 0f || viewHeight <= 0f) {
            fitWhenSized = true
            return
        }
        fitWhenSized = false
        viewport = Viewport.fit(chart.width, chart.height, viewWidth, viewHeight, maxScale = density)
    }

    fun zoomIn() = zoomAt(ZOOM_STEP, viewWidth / 2, viewHeight / 2)

    fun zoomOut() = zoomAt(1 / ZOOM_STEP, viewWidth / 2, viewHeight / 2)

    /** Zooms by [factor] around the screen point ([x], [y]). */
    fun zoomAt(factor: Float, x: Float, y: Float) {
        viewport = viewport.zoomAt(factor, x, y, MIN_ZOOM * density, MAX_ZOOM * density)
    }

    fun panBy(dx: Float, dy: Float) {
        viewport = viewport.panBy(dx, dy)
    }

    // Selection

    /** Selects the card at the screen point ([x], [y]), or nobody if there is no card there. */
    fun tapAt(x: Float, y: Float) {
        if (document == null) return
        selected = chart.cardAt(viewport.toChartX(x), viewport.toChartY(y))?.individual
    }

    fun select(xref: IndividualXref?) {
        selected = xref
    }

    /**
     * Selects [xref] and brings its card to the middle of the view, zoomed in enough to read it. If
     * the focused chart leaves [xref] out, the chart is focused on [xref] instead.
     */
    fun show(xref: IndividualXref) {
        if (focus != null && chart.card(xref) == null) return focusOn(xref)
        selected = xref
        centerOn(xref)
    }

    private fun centerOn(xref: IndividualXref) {
        val card = chart.card(xref) ?: return
        if (viewWidth <= 0f || viewHeight <= 0f) return
        viewport = viewport.centeredOn(card.centerX, card.centerY, viewWidth, viewHeight, READABLE_ZOOM * density, MAX_ZOOM * density)
    }

    // Focus

    /**
     * Charts only the part of the tree around [xref] (see [focusedTree]), selects [xref], and shows
     * the whole of that chart if it can be read that way, or else [xref] in the middle.
     */
    fun focusOn(xref: IndividualXref) {
        val document = document ?: return
        if (document.tree.individual(xref) == null) return
        focus = xref
        selected = xref
        chart = ChartLayout.of(focusedTree(document.tree, xref, focusGenerations))
        fit()
        if (viewport.scale < READABLE_ZOOM * density) centerOn(xref)
    }

    /** Charts the whole tree again, with the selected individual, if any, in the middle. */
    fun showWholeTree() {
        val document = document ?: return
        if (focus == null) return
        focus = null
        chart = document.layout
        selected?.let(::centerOn) ?: fit()
    }

    fun moreGenerations() = changeGenerations(1)

    fun fewerGenerations() = changeGenerations(-1)

    private fun changeGenerations(change: Int) {
        val generations = (focusGenerations + change).coerceIn(1, MAX_GENERATIONS)
        if (generations == focusGenerations) return
        focusGenerations = generations
        focus?.let(::focusOn)
    }

    // Finding

    /**
     * Finds the individuals named like [query] and shows the first. While the chart is focused, the
     * first is the first in the focused chart, if any is: typing does not take the chart away from
     * where it is focused unless nobody there matches.
     */
    fun search(query: String) {
        this.query = query
        matches = document?.names?.find(query).orEmpty()
        matchSet = matches.toHashSet()
        matchIndex = when {
            matches.isEmpty() -> -1
            focus != null -> matches.indexOfFirst { chart.card(it) != null }.coerceAtLeast(0)
            else -> 0
        }
        currentMatch?.let(::show)
    }

    fun nextMatch() = moveMatch(1)

    fun previousMatch() = moveMatch(-1)

    private fun moveMatch(step: Int) {
        if (matches.isEmpty()) return
        matchIndex = (matchIndex + step).mod(matches.size)
        show(matches[matchIndex])
    }

    companion object {
        const val ZOOM_STEP = 1.25f
        const val MIN_ZOOM = 0.05f
        const val MAX_ZOOM = 4f

        /** The least zoom at which a card's text can be read. */
        const val READABLE_ZOOM = 0.8f

        const val DEFAULT_GENERATIONS = 3
        const val MAX_GENERATIONS = 9
    }
}
