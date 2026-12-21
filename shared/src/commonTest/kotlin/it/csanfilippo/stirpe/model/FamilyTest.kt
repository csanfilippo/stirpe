package it.csanfilippo.stirpe.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FamilyTest {

    @Test
    fun acceptsUpToTwoSpousesAndAnyNumberOfChildren() {
        family("F1", spouses = listOf("A", "B"), children = listOf("C", "D", "E"))
        family("F2", spouses = listOf("A"))
        family("F3", children = listOf("C"))
    }

    @Test
    fun rejectsMoreThanTwoSpouses() {
        assertFailsWith<IllegalArgumentException> { family("F1", spouses = listOf("A", "B", "C")) }
    }

    @Test
    fun rejectsAnIndividualListedTwice() {
        assertFailsWith<IllegalArgumentException> { family("F1", spouses = listOf("A", "A")) }
        assertFailsWith<IllegalArgumentException> { family("F1", children = listOf("C", "C")) }
        assertFailsWith<IllegalArgumentException> { family("F1", spouses = listOf("A"), children = listOf("A")) }
    }

    @Test
    fun rejectsAFamilyWithNoMembers() {
        assertFailsWith<IllegalArgumentException> { family("F1") }
    }

    @Test
    fun membersAreSpousesThenChildren() {
        val family = family("F1", spouses = listOf("B", "A"), children = listOf("D", "C"))

        assertEquals(listOf(i("B"), i("A"), i("D"), i("C")), family.members)
    }

    @Test
    fun aChildIsBornIntoTheFamilyUnlessStated() {
        assertEquals(Pedigree.Birth, Child(i("C")).pedigree)
    }

    @Test
    fun hasEventsWhenAnyFamilyEventIsRecorded() {
        val couple = family("F1", spouses = listOf("A", "B"))

        assertFalse(couple.hasEvents)
        assertTrue(couple.copy(engagement = Event()).hasEvents)
        assertTrue(couple.copy(marriage = Event()).hasEvents)
        assertTrue(couple.copy(separation = Event()).hasEvents)
        assertTrue(couple.copy(divorce = Event()).hasEvents)
        assertTrue(couple.copy(annulment = Event()).hasEvents)
    }

    @Test
    fun statusIsTheLatestStageRecorded() {
        val couple = family("F1", spouses = listOf("A", "B"))
        val married = couple.copy(engagement = Event(), marriage = Event())

        assertEquals(CoupleStatus.Partners, couple.status)
        assertEquals(CoupleStatus.Engaged, couple.copy(engagement = Event()).status)
        assertEquals(CoupleStatus.Married, married.status)
        assertEquals(CoupleStatus.Separated, married.copy(separation = Event()).status)
        assertEquals(CoupleStatus.Divorced, married.copy(separation = Event(), divorce = Event()).status)
        assertEquals(CoupleStatus.Annulled, married.copy(annulment = Event()).status)
    }
}
