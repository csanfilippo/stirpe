package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.model.FamilyTree
import it.csanfilippo.stirpe.model.FamilyXref
import it.csanfilippo.stirpe.model.IndividualXref
import it.csanfilippo.stirpe.model.Sex

/**
 * A family tree laid out as a chart: one card per individual, the lines between them and the labels
 * on the lines, in abstract units with the origin at the top left. It says what to draw and where,
 * not how: the screen and the PDF export both draw from it.
 *
 * Generations are rows, from the oldest at the top. Spouses sit side by side, and each family's
 * children sit below it. Trees that are not connected to each other are placed side by side.
 */
class ChartLayout internal constructor(
    val cards: List<ChartCard>,
    val lines: List<ChartLine>,
    val labels: List<ChartLabel>,
    val width: Float,
    val height: Float,
) {
    private val cardsByIndividual: Map<IndividualXref, ChartCard> = cards.associateBy { it.individual }

    fun card(xref: IndividualXref): ChartCard? = cardsByIndividual[xref]

    /** The card at a point of the chart, if any. */
    fun cardAt(x: Float, y: Float): ChartCard? = cards.firstOrNull { it.contains(x, y) }

    companion object {
        const val CARD_WIDTH = 176f
        const val CARD_HEIGHT = 64f

        val EMPTY = ChartLayout(emptyList(), emptyList(), emptyList(), 0f, 0f)

        /** Lays out [tree]. The same tree always gives the same layout. */
        fun of(tree: FamilyTree): ChartLayout = ChartBuilder(tree).build()
    }
}

/** A point of the chart. */
data class ChartPoint(val x: Float, val y: Float)

/**
 * The card of one individual, [ChartLayout.CARD_WIDTH] by [ChartLayout.CARD_HEIGHT], with its top
 * left corner at [x], [y], and the text it shows.
 *
 * @property lifeSpan such as `1901 – 1975`, `b. 1950` or `1890 – ?`; empty when nothing is known.
 */
data class ChartCard(
    val individual: IndividualXref,
    val x: Float,
    val y: Float,
    val givenName: String,
    val surname: String,
    val lifeSpan: String,
    val sex: Sex,
    val deceased: Boolean,
) {
    val right: Float get() = x + ChartLayout.CARD_WIDTH
    val bottom: Float get() = y + ChartLayout.CARD_HEIGHT
    val centerX: Float get() = x + ChartLayout.CARD_WIDTH / 2
    val centerY: Float get() = y + ChartLayout.CARD_HEIGHT / 2

    fun contains(px: Float, py: Float): Boolean = px >= x && px <= right && py >= y && py <= bottom
}

enum class LineStyle { Solid, Dashed, Dotted }

/**
 * A line through [points]: between the spouses of [family], from [family] down to its children, or,
 * when [child] is set, the part that leads to that child alone.
 */
data class ChartLine(
    val points: List<ChartPoint>,
    val style: LineStyle,
    val family: FamilyXref,
    val child: IndividualXref? = null,
)

/**
 * Text centred on [center], such as `m. 1925` or `div. 1975` under a couple. The layout keeps a box
 * of [width] by [height] around it clear of cards, other labels and other couples' lines, so the
 * text never seems to belong to someone else.
 */
data class ChartLabel(
    val text: String,
    val center: ChartPoint,
    val family: FamilyXref,
) {
    /** Room for the text at 11 points in common fonts, with a little to spare. */
    val width: Float get() = text.length * CHAR_WIDTH + PADDING
    val height: Float get() = HEIGHT
    val left: Float get() = center.x - width / 2
    val top: Float get() = center.y - height / 2
    val right: Float get() = center.x + width / 2
    val bottom: Float get() = center.y + height / 2

    companion object {
        const val HEIGHT = 16f
        private const val CHAR_WIDTH = 6.5f
        private const val PADDING = 8f
    }
}
