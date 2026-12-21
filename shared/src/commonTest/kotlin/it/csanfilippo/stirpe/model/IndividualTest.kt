package it.csanfilippo.stirpe.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IndividualTest {

    @Test
    fun fullNameJoinsTheKnownParts() {
        assertEquals("Maria Grazia Rossi", PersonalName("Maria Grazia", "Rossi").fullName)
        assertEquals("Giovanni", PersonalName(given = "Giovanni").fullName)
        assertEquals("Rossi", PersonalName(surname = "Rossi").fullName)
        assertEquals("", PersonalName().fullName)
    }

    @Test
    fun blankValuesAreRejectedInFavourOfNull() {
        assertFailsWith<IllegalArgumentException> { PersonalName(given = " ") }
        assertFailsWith<IllegalArgumentException> { PersonalName(surname = "") }
        assertFailsWith<IllegalArgumentException> { Event(place = "  ") }
        assertFailsWith<IllegalArgumentException> { person("I1").copy(note = "") }
        assertFailsWith<IllegalArgumentException> { IndividualXref("") }
        assertFailsWith<IllegalArgumentException> { FamilyXref(" ") }
    }

    @Test
    fun aDeathWithoutDetailsStillMeansDeceased() {
        val living = person("I1")

        assertFalse(living.isDeceased)
        assertTrue(living.copy(death = Event()).isDeceased)
    }

    @Test
    fun sexIsUnknownUnlessStated() {
        assertEquals(Sex.Unknown, person("I1").sex)
    }
}
