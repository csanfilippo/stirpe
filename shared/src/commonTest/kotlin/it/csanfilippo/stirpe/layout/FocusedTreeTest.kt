package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.model.FamilyTree
import it.csanfilippo.stirpe.model.FamilyXref
import it.csanfilippo.stirpe.model.IndividualXref
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FocusedTreeTest {

    private fun i(xref: String) = IndividualXref(xref)

    /** Seven generations through "me", with relatives on every side who are not in the direct line. */
    private val tree = sketch {
        family("F1", "ggf", "ggm", children = listOf("gf"))
        family("F2", "gf", "gm", children = listOf("dad", "aunt"))
        family("F3", "dad", "mum", children = listOf("me", "brother"))
        family("F4", "inLawDad", "inLawMum", children = listOf("wife"))
        family("F5", "me", "wife", children = listOf("son"))
        family("F6", "son", "daughterInLaw", children = listOf("grandson"))
        family("F7", "grandson", "granddaughterInLaw", children = listOf("greatGrandson"))
        family("F8", "aunt", "uncle", children = listOf("cousin"))
        family("F9", "dad", "stepmum", children = listOf("halfSister"))
    }

    private fun focused(generations: Int) = focusedTree(tree, i("me"), generations)

    private fun FamilyTree.xrefs() = individuals.map { it.xref.value }.toSet()

    @Test
    fun keepsTheDirectLineBothWaysWithTheSpousesOfDescendants() {
        assertEquals(
            setOf("me", "wife", "dad", "mum", "gf", "gm", "son", "daughterInLaw", "grandson", "granddaughterInLaw"),
            focused(2).xrefs(),
        )
    }

    @Test
    fun keepsOnlyTheFamiliesThatJoinTheIndividualsKept() {
        val families = focused(2).families.associateBy { it.xref.value }
        assertEquals(setOf("F2", "F3", "F5", "F6", "F7"), families.keys)
        // The aunt and the brother are not part of the focused chart.
        assertEquals(listOf(i("dad")), families.getValue("F2").children.map { it.individual })
        assertEquals(listOf(i("me")), families.getValue("F3").children.map { it.individual })
        // The grandson's marriage is kept, to join the couple, but not its child, a generation too far.
        assertEquals(listOf(i("grandson"), i("granddaughterInLaw")), families.getValue("F7").spouses)
        assertEquals(emptyList(), families.getValue("F7").children)
        // Families keep their events.
        assertEquals(tree.family(FamilyXref("F5")), families.getValue("F5"))
    }

    @Test
    fun widensWithTheNumberOfGenerations() {
        assertEquals(setOf("me", "wife"), focused(0).xrefs())
        assertEquals(setOf("me", "wife", "dad", "mum", "son", "daughterInLaw"), focused(1).xrefs())
        assertTrue("ggf" in focused(3).xrefs() && "greatGrandson" in focused(3).xrefs())
        assertEquals(focused(3).xrefs(), focused(9).xrefs())
    }

    @Test
    fun isEmptyForSomeoneWhoIsNotInTheTree() {
        assertEquals(0, focusedTree(tree, i("nobody"), 3).individuals.size)
    }

    @Test
    fun focusedChartsOfLargeTreesAreDrawnCorrectly() {
        val tree = randomTree(individuals = 600, seed = 11)
        val random = Random(5)
        val people = tree.individuals.toList()
        repeat(25) {
            val focus = people[random.nextInt(people.size)].xref
            val part = focusedTree(tree, focus, generations = 1 + it % 5)
            val problems = invariantProblems(part, ChartLayout.of(part))
            assertTrue(problems.isEmpty(), "Around $focus:\n" + problems.take(20).joinToString("\n"))
        }
    }
}
