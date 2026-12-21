package it.csanfilippo.stirpe.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FamilyTreeTest {

    /**
     * GF + GM have P. P married S2 in 1950 (child C3), then S1 in 1960 (children C1, C2).
     * F2 is added before F3 on purpose, so that ordering by marriage date is visible.
     */
    private val tree = FamilyTree.EMPTY
        .withIndividuals("GF", "GM", "P", "S1", "S2", "C1", "C2", "C3")
        .withFamilies(
            family("F1", spouses = listOf("GF", "GM"), children = listOf("P")),
            family("F2", spouses = listOf("P", "S1"), children = listOf("C1", "C2"), marriage = Event(year(1960))),
            family("F3", spouses = listOf("P", "S2"), children = listOf("C3"), marriage = Event(year(1950))),
        )

    // Lookups and order

    @Test
    fun anEmptyTreeHasNoIndividualsOrFamilies() {
        assertTrue(FamilyTree.EMPTY.individuals.isEmpty())
        assertTrue(FamilyTree.EMPTY.families.isEmpty())
    }

    @Test
    fun individualsAndFamiliesCanBeLookedUpByXref() {
        assertEquals(person("P"), tree.individual(i("P")))
        assertEquals(listOf(i("GF"), i("GM")), tree.family(f("F1"))?.spouses)
        assertNull(tree.individual(i("nobody")))
        assertNull(tree.family(f("F9")))
    }

    @Test
    fun individualsAndFamiliesKeepTheOrderTheyWereAddedIn() {
        val updated = tree.updateIndividual(person("GM", "Anna"))

        assertEquals(listOf("GF", "GM", "P", "S1", "S2", "C1", "C2", "C3"), updated.individuals.toList().xrefValues())
        assertEquals(listOf("F1", "F2", "F3"), updated.families.map { it.xref.value })
    }

    @Test
    fun queriesAboutAnUnknownXrefReturnNothing() {
        assertTrue(tree.parents(i("nobody")).isEmpty())
        assertTrue(tree.familiesAsSpouse(i("nobody")).isEmpty())
        assertTrue(tree.ancestors(i("nobody")).isEmpty())
    }

    // Relationships

    @Test
    fun parentsSpousesAndChildrenFollowTheFamilies() {
        assertEquals(listOf("GF", "GM"), tree.parents(i("P")).xrefValues())
        assertEquals(listOf("P", "S1"), tree.parents(i("C1")).xrefValues())
        assertEquals(listOf("S2", "S1"), tree.spouses(i("P")).xrefValues())
        assertEquals(listOf("C3", "C1", "C2"), tree.children(i("P")).xrefValues())
        assertTrue(tree.parents(i("GF")).isEmpty())
    }

    @Test
    fun familiesAsSpouseAreOrderedByMarriageDateWithUndatedFamiliesLast() {
        val withUndated = tree
            .withIndividuals("S3", "S4")
            .withFamilies(
                family("F4", spouses = listOf("P", "S3")),
                family("F5", spouses = listOf("S4", "P")),
            )

        assertEquals(listOf("F3", "F2", "F4", "F5"), withUndated.familiesAsSpouse(i("P")).map { it.xref.value })
        assertEquals(listOf("F1"), withUndated.familiesAsChild(i("P")).map { it.xref.value })
    }

    @Test
    fun siblingsShareAFamilyAndHalfSiblingsShareOnlyAParent() {
        assertEquals(listOf("C2"), tree.siblings(i("C1")).xrefValues())
        assertEquals(listOf("C3"), tree.halfSiblings(i("C1")).xrefValues())
        assertTrue(tree.siblings(i("C3")).isEmpty())
        assertEquals(listOf("C1", "C2"), tree.halfSiblings(i("C3")).xrefValues())
    }

    @Test
    fun ancestorsAndDescendantsFollowEveryLine() {
        assertEquals(setOf("P", "S1", "GF", "GM"), tree.ancestors(i("C1")).xrefValues())
        assertEquals(setOf("P", "C1", "C2", "C3"), tree.descendants(i("GF")).xrefValues())
        assertTrue(tree.ancestors(i("GF")).isEmpty())
        assertTrue(tree.descendants(i("C1")).isEmpty())
    }

    /** GF + GM have A and B. A's child CA marries B's child CB; their child is K. */
    private val cousins = FamilyTree.EMPTY
        .withIndividuals("GF", "GM", "A", "X", "B", "Y", "CA", "CB", "K")
        .withFamilies(
            family("F1", spouses = listOf("GF", "GM"), children = listOf("A", "B")),
            family("F2", spouses = listOf("A", "X"), children = listOf("CA")),
            family("F3", spouses = listOf("B", "Y"), children = listOf("CB")),
            family("F4", spouses = listOf("CA", "CB"), children = listOf("K")),
        )

    @Test
    fun cousinsCanMarryAndSharedAncestorsCountOnce() {
        assertEquals(setOf("CA", "CB", "A", "X", "B", "Y", "GF", "GM"), cousins.ancestors(i("K")).xrefValues())
        assertEquals(setOf("A", "B", "CA", "CB", "K"), cousins.descendants(i("GF")).xrefValues())
    }

    @Test
    fun adoptiveAndFosterParentsCountAsParentsAndAncestors() {
        // C1 was born to P and S1, adopted by A1 and A2, and fostered by FO.
        val adopted = tree
            .withIndividuals("A1", "A2", "FO")
            .withFamilies(
                Family(f("F4"), spouses = listOf(i("A1"), i("A2")), children = listOf(Child(i("C1"), Pedigree.Adopted))),
                Family(f("F5"), spouses = listOf(i("FO")), children = listOf(Child(i("C1"), Pedigree.Foster))),
            )

        assertEquals(
            listOf(Pedigree.Birth, Pedigree.Adopted, Pedigree.Foster),
            adopted.familiesAsChild(i("C1")).map { family -> family.children.single { it.individual == i("C1") }.pedigree },
        )
        assertEquals(listOf("P", "S1", "A1", "A2", "FO"), adopted.parents(i("C1")).xrefValues())
        assertEquals(setOf("P", "S1", "GF", "GM", "A1", "A2", "FO"), adopted.ancestors(i("C1")).xrefValues())
        assertEquals(listOf("C1"), adopted.children(i("A1")).xrefValues())
        assertEquals(listOf("C2"), adopted.siblings(i("C1")).xrefValues())
    }

    // Cycles

    @Test
    fun noOneCanBecomeTheirOwnAncestor() {
        val childAsParentOfTheirGrandfather = family("F9", spouses = listOf("C1"), children = listOf("GF"))
        val childAsParentOfTheirFather = family("F9", spouses = listOf("C1"), children = listOf("P"))

        assertTrue(tree.createsCycle(childAsParentOfTheirGrandfather))
        assertTrue(tree.createsCycle(childAsParentOfTheirFather))
        assertFailsWith<IllegalArgumentException> { tree.addFamily(childAsParentOfTheirGrandfather) }
        assertFailsWith<IllegalArgumentException> { tree.addFamily(childAsParentOfTheirFather) }
    }

    @Test
    fun updatingAFamilyIsCheckedForCyclesToo() {
        val f2 = tree.family(f("F2"))!!
        val grandmotherAsChildOfHerSon = f2.copy(children = f2.children + Child(i("GM")))

        assertFalse(tree.createsCycle(f2))
        assertTrue(tree.createsCycle(grandmotherAsChildOfHerSon))
        assertFailsWith<IllegalArgumentException> { tree.updateFamily(grandmotherAsChildOfHerSon) }
    }

    // Edits

    @Test
    fun anXrefValueIsUsedOnlyOnceAcrossIndividualsAndFamilies() {
        assertFailsWith<IllegalArgumentException> { tree.addIndividual(person("P")) }
        assertFailsWith<IllegalArgumentException> { tree.addIndividual(person("F1")) }
        assertFailsWith<IllegalArgumentException> { tree.addFamily(family("F1", spouses = listOf("C1"))) }
        assertFailsWith<IllegalArgumentException> { tree.addFamily(family("GF", spouses = listOf("C1"))) }
    }

    @Test
    fun familyMembersMustBeInTheTree() {
        assertFailsWith<IllegalArgumentException> { tree.addFamily(family("F9", spouses = listOf("C1", "nobody"))) }
    }

    @Test
    fun updateIndividualReplacesTheDataAndKeepsTheRelationships() {
        val updated = tree.updateIndividual(person("P", "Paolo", "Rossi"))

        assertEquals("Paolo Rossi", updated.individual(i("P"))?.name?.fullName)
        assertEquals(listOf("C3", "C1", "C2"), updated.children(i("P")).xrefValues())
    }

    @Test
    fun editsNeedAnExistingXref() {
        assertFailsWith<IllegalArgumentException> { tree.updateIndividual(person("nobody")) }
        assertFailsWith<IllegalArgumentException> { tree.removeIndividual(i("nobody")) }
        assertFailsWith<IllegalArgumentException> { tree.updateFamily(family("F9", spouses = listOf("P"))) }
        assertFailsWith<IllegalArgumentException> { tree.removeFamily(f("F9")) }
    }

    @Test
    fun removingAnIndividualUnlinksThemAndDropsFamiliesLeftEmpty() {
        val removed = tree
            .removeIndividual(i("C3"))
            .removeIndividual(i("S2"))
            .removeIndividual(i("P"))

        assertNull(removed.individual(i("P")))
        assertNull(removed.family(f("F3")), "F3 had only P left")
        assertEquals(emptyList(), removed.family(f("F1"))?.children)
        assertEquals(listOf(i("S1")), removed.family(f("F2"))?.spouses)
        assertEquals(listOf("C1", "C2"), removed.children(i("S1")).xrefValues())
    }

    @Test
    fun aFamilyLeftWithOneSpouseIsKeptWhileItRecordsAnEvent() {
        val removed = tree.removeIndividual(i("S2")).removeIndividual(i("C3"))

        val f3 = removed.family(f("F3"))
        assertEquals(listOf(i("P")), f3?.spouses)
        assertEquals(Event(year(1950)), f3?.marriage)
    }

    @Test
    fun removingAnOnlyPartnerLeavesNoEmptyPartnership() {
        val withPartner = tree
            .withIndividuals("S3")
            .withFamilies(family("F4", spouses = listOf("P", "S3")))

        val removed = withPartner.removeIndividual(i("S3"))

        assertNull(removed.family(f("F4")))
        assertEquals(listOf("F3", "F2"), removed.familiesAsSpouse(i("P")).map { it.xref.value })
    }

    @Test
    fun removingTheOnlyChildOfASingleParentLeavesNoEmptyFamily() {
        val singleParent = tree
            .withIndividuals("K")
            .withFamilies(family("F4", spouses = listOf("C1"), children = listOf("K")))

        val removed = singleParent.removeIndividual(i("K"))

        assertNull(removed.family(f("F4")))
    }

    @Test
    fun aFamilyLeftWithChildrenIsKeptEvenWithoutEvents() {
        val withChild = tree
            .withIndividuals("S3", "K")
            .withFamilies(family("F4", spouses = listOf("P", "S3"), children = listOf("K")))

        val removed = withChild.removeIndividual(i("S3"))

        assertEquals(listOf(i("P")), removed.family(f("F4"))?.spouses)
        assertEquals(listOf("P"), removed.parents(i("K")).xrefValues())
    }

    @Test
    fun updateFamilyCanReorderAndAddChildren() {
        val f2 = tree.family(f("F2"))!!
        val updated = tree
            .withIndividuals("C4")
            .updateFamily(f2.copy(children = listOf(Child(i("C4")), Child(i("C2")), Child(i("C1")))))

        assertEquals(listOf("C4", "C2", "C1"), updated.children(i("S1")).xrefValues())
        assertEquals(listOf("P", "S1"), updated.parents(i("C4")).xrefValues())
    }

    @Test
    fun removingAFamilyKeepsItsMembers() {
        val removed = tree.removeFamily(f("F3"))

        assertEquals(person("C3"), removed.individual(i("C3")))
        assertTrue(removed.parents(i("C3")).isEmpty())
        assertEquals(listOf("S1"), removed.spouses(i("P")).xrefValues())
    }

    @Test
    fun editsLeaveTheOriginalTreeUnchanged() {
        val copy = FamilyTree.EMPTY
            .withIndividuals("GF", "GM", "P", "S1", "S2", "C1", "C2", "C3")
            .withFamilies(*tree.families.toTypedArray())

        val edited = tree.removeIndividual(i("P"))

        assertEquals(copy, tree)
        assertNotEquals(tree, edited)
    }

    @Test
    fun newXrefsAreNotInUse() {
        assertEquals(i("I1"), FamilyTree.EMPTY.newIndividualXref())
        assertEquals(i("I2"), FamilyTree.EMPTY.withIndividuals("I1", "I3").newIndividualXref())
        assertEquals(f("F4"), tree.newFamilyXref())

        val familyNamedI2 = FamilyTree.EMPTY
            .withIndividuals("I1")
            .withFamilies(family("I2", spouses = listOf("I1")))
        assertEquals(i("I3"), familyNamedI2.newIndividualXref())
    }

    // Building a whole tree at once

    @Test
    fun ofBuildsTheSameTreeAsEditsInTheSameOrder() {
        val built = FamilyTree.of(tree.individuals, tree.families)

        assertEquals(tree, built)
        assertEquals(tree.individuals.toList(), built.individuals.toList())
        assertEquals(tree.families.toList(), built.families.toList())
        assertEquals(cousins, FamilyTree.of(cousins.individuals, cousins.families))
    }

    @Test
    fun ofRejectsAnXrefUsedTwice() {
        assertFailsWith<IllegalArgumentException> {
            FamilyTree.of(listOf(person("A"), person("A")), emptyList())
        }
        assertFailsWith<IllegalArgumentException> {
            FamilyTree.of(listOf(person("A"), person("B")), listOf(family("A", spouses = listOf("B"))))
        }
        assertFailsWith<IllegalArgumentException> {
            FamilyTree.of(
                listOf(person("A"), person("B")),
                listOf(family("F1", spouses = listOf("A")), family("F1", spouses = listOf("B"))),
            )
        }
    }

    @Test
    fun ofRejectsFamilyMembersNotInTheTree() {
        assertFailsWith<IllegalArgumentException> {
            FamilyTree.of(listOf(person("A")), listOf(family("F1", spouses = listOf("A"), children = listOf("B"))))
        }
    }

    @Test
    fun ofRejectsALoopOfDescent() {
        // A is the parent of B, B of C, and C of A. D descends from the loop.
        val error = assertFailsWith<IllegalArgumentException> {
            FamilyTree.of(
                listOf(person("A"), person("B"), person("C"), person("D")),
                listOf(
                    family("F1", spouses = listOf("A"), children = listOf("B")),
                    family("F2", spouses = listOf("B"), children = listOf("C", "D")),
                    family("F3", spouses = listOf("C"), children = listOf("A")),
                ),
            )
        }
        assertTrue(error.message.orEmpty().contains("[A, B, C, D]"), error.message)
    }

    @Test
    fun ofHandlesAVeryLongLineOfDescent() {
        val generations = 10_000
        val line = FamilyTree.of(
            (1..generations).map { person("G$it") },
            (1 until generations).map { family("F$it", spouses = listOf("G$it"), children = listOf("G${it + 1}")) },
        )

        assertEquals(generations - 1, line.ancestors(i("G$generations")).size)
        assertEquals(generations - 1, line.descendants(i("G1")).size)
    }
}
