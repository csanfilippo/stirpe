package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.gedcom.GedcomReader
import it.csanfilippo.stirpe.layout.ChartLayout.Companion.CARD_HEIGHT
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTimedValue

class LayoutPerformanceTest {

    /** The MVP's target (H3): open and lay out a file of 2,000 individuals in under 2 seconds. */
    @Test
    fun opensAndLaysOutTwoThousandIndividualsQuickly() {
        val tree = randomTree(individuals = 2_000, seed = 7)
        val file = gedcomOf(tree)
        ChartLayout.of(GedcomReader.read(file).tree) // The first run loads the classes.

        val (layout, took) = measureTimedValue { ChartLayout.of(GedcomReader.read(file).tree) }

        println("Read and laid out ${layout.cards.size} individuals in $took")
        assertTrue(took < 2.seconds, "Took $took")
        assertEquals(tree.individuals.size, layout.cards.size)
        // Among other things, no two families' buses run along each other however many overlap...
        val problems = invariantProblems(tree, layout)
        assertTrue(problems.isEmpty(), problems.take(20).joinToString("\n"))
        // ...because rows with many of them are further apart than the others.
        val gaps = layout.cards.map { it.y }.distinct().sorted().zipWithNext { above, below -> below - above - CARD_HEIGHT }
        assertTrue(gaps.max() > gaps.min(), "Gaps between rows: ${gaps.distinct()}")
    }
}
