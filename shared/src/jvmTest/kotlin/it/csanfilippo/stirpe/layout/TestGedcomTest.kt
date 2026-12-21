package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.gedcom.GedcomReader
import kotlin.test.Test
import kotlin.test.assertEquals

class TestGedcomTest {

    /** The file [gedcomOf] writes reads back as the same individuals, so UI tests see what the sketch says. */
    @Test
    fun writesWhatReadsBackAsTheSameIndividuals() {
        for (tree in listOf(TreeSketches.remarriage, TreeSketches.incompleteFamilies)) {
            val read = GedcomReader.read(gedcomOf(tree)).tree
            for (individual in tree.individuals) {
                val back = read.individual(individual.xref)!!
                assertEquals(individual.name, back.name)
                assertEquals(individual.sex, back.sex)
                assertEquals(individual.birth?.date, back.birth?.date)
                assertEquals(individual.death?.date, back.death?.date)
            }
        }
    }
}
