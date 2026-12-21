package it.csanfilippo.stirpe.ui

import it.csanfilippo.stirpe.layout.ChartLayout
import it.csanfilippo.stirpe.layout.sketch
import kotlin.test.Test
import kotlin.test.assertEquals

class NameIndexTest {

    private val tree = sketch {
        man("p1", "Salvatore Rossi")
        woman("p2", "Zoë Müller")
        person("p3", "Łukasz D'Angelo-Nowak")
        woman("p4", "Agnès Rossini")
        man("p5", "José Rossi")
        family("F1", "p1", "p2", children = listOf("p4", "p5", "p3"))
    }
    private val layout = ChartLayout.of(tree)
    private val names = NameIndex(tree, layout)

    private fun find(query: String) = names.find(query).map { it.value }

    @Test
    fun findsWordsThatStartTheNameInAnyCaseOrOrder() {
        assertEquals(setOf("p1", "p4", "p5"), find("ROSS").toSet())
        assertEquals(listOf("p5"), find("rossi jos"))
        assertEquals(listOf("p1"), find("salvatore rossi"))
    }

    @Test
    fun ignoresAccents() {
        assertEquals(listOf("p2"), find("zoe muller"))
        assertEquals(listOf("p3"), find("lukasz"))
        assertEquals(listOf("p4"), find("agnes"))
        assertEquals(listOf("p5"), find("JOSÉ"))
    }

    @Test
    fun splitsNamesAtHyphensAndApostrophes() {
        assertEquals(listOf("p3"), find("nowak"))
        assertEquals(listOf("p3"), find("angelo"))
        assertEquals(listOf("p3"), find("d'ang"))
    }

    @Test
    fun matchesOnlyTheStartOfWords() {
        assertEquals(emptyList(), find("ssi"))
        assertEquals(emptyList(), find("nobody"))
    }

    @Test
    fun findsNothingForABlankQuery() {
        assertEquals(emptyList(), find(""))
        assertEquals(emptyList(), find("   "))
    }

    @Test
    fun listsMatchesInTheOrderTheChartIsRead() {
        val expected = listOf("p1", "p4", "p5").sortedWith(
            compareBy({ layout.card(it.toXref())!!.y }, { layout.card(it.toXref())!!.x }),
        )
        assertEquals(expected, find("ross"))
        // Parents are above their children, so they come first.
        assertEquals("p1", find("ross").first())
    }

    private fun String.toXref() = it.csanfilippo.stirpe.model.IndividualXref(this)
}
