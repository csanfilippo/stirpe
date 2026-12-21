package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.layout.ChartLayout.Companion.CARD_HEIGHT
import it.csanfilippo.stirpe.layout.ChartLayout.Companion.CARD_WIDTH
import it.csanfilippo.stirpe.model.FamilyTree
import it.csanfilippo.stirpe.model.FamilyXref
import it.csanfilippo.stirpe.model.IndividualXref
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChartLayoutTest {

    private fun i(xref: String) = IndividualXref(xref)

    private fun ChartLayout.at(xref: String): ChartCard = assertNotNull(card(i(xref)), "No card for $xref")

    // What holds for every tree

    @Test
    fun everyTreeIsDrawnCorrectly() {
        for ((name, tree) in TreeSketches.all) {
            val problems = invariantProblems(tree, ChartLayout.of(tree))
            assertTrue(problems.isEmpty(), "$name:\n" + problems.joinToString("\n"))
        }
    }

    @Test
    fun randomTreesAreDrawnCorrectly() {
        for (seed in 1..40) {
            val tree = randomTree(individuals = 150, seed = seed, founders = 1 + seed % 3)
            val problems = invariantProblems(tree, ChartLayout.of(tree))
            assertTrue(problems.isEmpty(), "Seed $seed:\n" + problems.take(20).joinToString("\n"))
        }
    }

    @Test
    fun theSameTreeAlwaysGivesTheSameLayout() {
        for (tree in TreeSketches.all.values) {
            val first = ChartLayout.of(tree)
            val second = ChartLayout.of(tree)
            assertEquals(first.cards, second.cards)
            assertEquals(first.lines, second.lines)
            assertEquals(first.labels, second.labels)
        }
    }

    @Test
    fun anEmptyTreeHasAnEmptyChart() {
        val layout = ChartLayout.of(FamilyTree.EMPTY)

        assertTrue(layout.cards.isEmpty())
        assertEquals(0f, layout.width)
    }

    // Particular trees

    @Test
    fun drawsACoupleSideBySideWithTheirChildrenCentredBelow() {
        val layout = ChartLayout.of(TreeSketches.nuclearFamily)
        val dad = layout.at("dad")
        val mum = layout.at("mum")
        val children = listOf("c1", "c2", "c3").map { layout.at(it) }

        assertEquals(dad.y, mum.y)
        assertTrue(dad.right < mum.x, "Husband left of wife, as the family lists them")
        assertTrue(children.all { it.y == children[0].y && it.y > dad.y })
        val coupleMiddle = (dad.right + mum.x) / 2
        assertEquals(coupleMiddle, children.map { it.centerX }.average().toFloat(), 1f)
        assertEquals(listOf("m. 1925"), layout.labels.map { it.text })
        assertEquals("Giovanni", dad.givenName)
        assertEquals("Russo", dad.surname)
        assertEquals("1900 – 1970", dad.lifeSpan)
        assertTrue(dad.deceased)
        assertEquals("b. 1905", mum.lifeSpan)
    }

    @Test
    fun drawsEachMarriageOfAChainOfRemarriagesSideBySide() {
        val layout = ChartLayout.of(TreeSketches.remarriage)
        val row = listOf("w2", "a", "w1", "h2").map { layout.at(it) }

        assertTrue(row.all { it.y == row[0].y })
        assertEquals(row.sortedBy { it.x }, row, "Second wife, husband, first wife, her second husband")
        // Each couple's children are below that couple, between the neighbouring couples' children.
        val c3 = layout.at("c3")
        val c1 = layout.at("c1")
        val c4 = layout.at("c4")
        assertTrue(c3.x < c1.x && c1.x < c4.x)
        assertEquals(setOf("m. 1908", "div. 1950", "m. 1955", "m. 1952"), layout.labels.map { it.text }.toSet())
        // The sister is beside her brother, not beyond his wives.
        assertTrue(layout.at("s").right < layout.at("w2").x)
    }

    @Test
    fun drawsTheMarriagesOfOneManInOrder() {
        val layout = ChartLayout.of(TreeSketches.threeMarriages)

        assertEquals(listOf("w1", "hub", "w2", "w3"), listOf("w1", "hub", "w2", "w3").sortedBy { layout.at(it).x })
        assertEquals(
            listOf("a1", "a2", "b1", "c1", "c2"),
            listOf("a1", "a2", "b1", "c1", "c2").sortedBy { layout.at(it).x },
        )
    }

    @Test
    fun drawsCousinsWhoMarryOnceEach() {
        val layout = ChartLayout.of(TreeSketches.cousinMarriage)

        assertEquals(layout.at("k1").y, layout.at("k2").y)
        assertEquals(CARD_WIDTH + 40f, abs(layout.at("k2").x - layout.at("k1").x), "Side by side")
        assertTrue(layout.at("z1").y > layout.at("k1").y)
    }

    @Test
    fun drawsAManBesideTheNieceHeMarried() {
        val layout = ChartLayout.of(TreeSketches.uncleAndNiece)
        val uncle = layout.at("uncle")
        val niece = layout.at("niece")

        assertEquals(uncle.y, niece.y)
        assertTrue(uncle.y > layout.at("sister").y)
        // The line from his parents passes the row between in a channel of its own (checked by
        // everyTreeIsDrawnCorrectly), and ends on him.
        val line = layout.lines.single { it.child == i("uncle") }
        assertTrue(line.points.size > 2)
    }

    @Test
    fun drawsSpousesThatCannotShareARowInDifferentRows() {
        val layout = ChartLayout.of(TreeSketches.spousesInDifferentRows)

        assertTrue(layout.at("d").y < layout.at("a").y)
        assertTrue(layout.at("a").y < layout.at("c").y)
        assertTrue(layout.at("c").y < layout.at("x").y)
    }

    @Test
    fun drawsEachGenerationOfALongLineInARowOfItsOwn() {
        val layout = ChartLayout.of(TreeSketches.twelveGenerations)
        val rows = (0..12).map { layout.at("g${it}a").y }

        assertEquals(rows.sorted(), rows)
        assertEquals(13, rows.distinct().size)
        // Parents of a spouse who married in sit in the row just above that spouse.
        assertEquals(layout.at("g4b").y - (CARD_HEIGHT + 88f), layout.at("pp4a").y)
    }

    @Test
    fun drawsAnAdoptedChildWithADashedLineBesideTheLineFromTheBirthParents() {
        val layout = ChartLayout.of(TreeSketches.incompleteFamilies)
        val lines = layout.lines.filter { it.child == i("adoptee") }

        assertEquals(
            mapOf(FamilyXref("F3") to LineStyle.Solid, FamilyXref("F4") to LineStyle.Dashed),
            lines.associate { it.family to it.style },
        )
        assertEquals(2, lines.map { it.points.last().x }.distinct().size, "The two lines reach the card at different places")
    }

    @Test
    fun joinsSiblingsWithoutParentsWithABar() {
        val layout = ChartLayout.of(TreeSketches.incompleteFamilies)
        val lines = layout.lines.filter { it.family == FamilyXref("F2") }

        assertEquals(setOf(i("orphan1"), i("orphan2"), i("orphan3")), lines.mapNotNull { it.child }.toSet())
        assertEquals(1, lines.count { it.child == null })
    }

    @Test
    fun keepsEachMarriageLabelOffTheLinesOfTheOtherMarriages() {
        val layout = ChartLayout.of(TreeSketches.threeMarriages)
        val label = layout.labels.single { it.family == FamilyXref("F2") }
        val others = layout.lines.filter { it.family != FamilyXref("F2") }

        assertTrue(
            others.none { line -> line.points.zipWithNext().any { (a, b) -> segmentMeetsBox(a.x, a.y, b.x, b.y, label.left, label.top, label.right, label.bottom) } },
            "${label.text} is clear of the line to the third wife",
        )
        // That line runs below the label of the second marriage, and carries its own.
        val third = layout.lines.single { it.family == FamilyXref("F3") && it.points.size == 4 }
        assertTrue(third.points[1].y > label.bottom)
        assertEquals(third.points[1].y, layout.labels.single { it.family == FamilyXref("F3") }.center.y)
    }

    @Test
    fun drawsOneLineBetweenACoupleMarriedTwiceWithBothLabelsReadable() {
        val layout = ChartLayout.of(TreeSketches.marriedTwice)
        val coupleLines = layout.lines.filter { it.child == null && it.family in listOf(FamilyXref("F1"), FamilyXref("F2")) && it.points.size == 2 && it.points[0].y == it.points[1].y && it.points[0].y == layout.at("a").centerY }

        assertEquals(1, coupleLines.size, "One line between them, without the strokes of the divorce they married again after")
        val labels = layout.labels.filter { it.family in listOf(FamilyXref("F1"), FamilyXref("F2")) }.sortedBy { it.center.y }
        assertEquals(listOf("div. 1930", "m. 1935"), labels.map { it.text })
        assertTrue(labels[0].bottom < labels[1].top, "One above the other")
        assertEquals(labels[0].center.x, labels[1].center.x)
        // The same for a childless couple.
        val childless = layout.labels.filter { it.family in listOf(FamilyXref("F3"), FamilyXref("F4")) }.sortedBy { it.center.y }
        assertEquals(listOf("div. 1955", "m. 1960"), childless.map { it.text })
        assertTrue(childless[0].bottom < childless[1].top)
    }

    @Test
    fun placesSeparateTreesApartAndStartsAtTheOrigin() {
        val layout = ChartLayout.of(TreeSketches.separateTrees)

        assertEquals(0f, layout.cards.minOf { it.x })
        assertEquals(0f, layout.cards.minOf { it.y })
        assertTrue(layout.width >= layout.cards.maxOf { it.right })
        assertTrue(layout.height >= layout.cards.maxOf { it.bottom })
    }

    @Test
    fun findsTheCardAtAPoint() {
        val layout = ChartLayout.of(TreeSketches.nuclearFamily)
        val mum = layout.at("mum")

        assertEquals(mum, layout.cardAt(mum.x + 1, mum.bottom - 1))
        assertNull(layout.cardAt(mum.x - 1, mum.y))
    }

    @Test
    fun drawsADivorceWithTwoStrokesAcrossTheCoupleLine() {
        val layout = ChartLayout.of(TreeSketches.remarriage)
        val divorced = layout.lines.filter { it.family == FamilyXref("F2") && it.child == null }
        val married = layout.lines.filter { it.family == FamilyXref("F3") && it.child == null }

        // The couple line, the two strokes, the line down and the bus.
        assertEquals(5, divorced.size)
        assertEquals(3, married.size)
    }

    // Helpers

    @Test
    fun isotonicRegressionPoolsValuesOutOfOrder() {
        val result = isotonic(doubleArrayOf(1.0, 3.0, 2.0, 4.0), doubleArrayOf(1.0, 1.0, 1.0, 1.0))

        assertEquals(listOf(1.0, 2.5, 2.5, 4.0), result.toList())
        assertEquals(
            listOf(2.75, 2.75),
            isotonic(doubleArrayOf(3.0, 2.0), doubleArrayOf(3.0, 1.0)).toList(),
        )
    }

    @Test
    fun countsPairsOutOfOrder() {
        assertEquals(0L, inversions(floatArrayOf(1f, 2f, 2f, 3f)))
        assertEquals(3L, inversions(floatArrayOf(3f, 2f, 1f)))
        assertEquals(1L, inversions(floatArrayOf(1f, 3f, 2f)))
    }
}
