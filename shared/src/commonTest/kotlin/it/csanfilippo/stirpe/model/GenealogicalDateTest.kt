package it.csanfilippo.stirpe.model

import it.csanfilippo.stirpe.model.GenealogicalDate.After
import it.csanfilippo.stirpe.model.GenealogicalDate.Approximate
import it.csanfilippo.stirpe.model.GenealogicalDate.Before
import it.csanfilippo.stirpe.model.GenealogicalDate.Between
import it.csanfilippo.stirpe.model.GenealogicalDate.Phrase
import it.csanfilippo.stirpe.model.GenealogicalDate.Simple
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class GenealogicalDateTest {

    @Test
    fun betweenAcceptsBoundsInOrderEvenAtMixedPrecision() {
        Between(PartialDate(1900), PartialDate(1910))
        Between(PartialDate(1900), PartialDate(1900))
        // March 1900 lies within 1900, so "between March 1900 and 1900" is consistent.
        Between(PartialDate(1900, 3), PartialDate(1900))
    }

    @Test
    fun betweenRejectsReversedBounds() {
        assertFailsWith<IllegalArgumentException> { Between(PartialDate(1910), PartialDate(1900)) }
        assertFailsWith<IllegalArgumentException> { Between(PartialDate(1900, 5, 2), PartialDate(1900, 5, 1)) }
    }

    @Test
    fun phraseCannotBeBlank() {
        assertFailsWith<IllegalArgumentException> { Phrase(" ") }
    }

    @Test
    fun approximateMeansAboutUnlessStated() {
        assertEquals(Approximation.About, Approximate(PartialDate(1900)).approximation)
    }

    @Test
    fun sortDateIsTheNamedDateOrTheEarliestBound() {
        val date = PartialDate(1901, 3)

        assertEquals(date, Simple(date).sortDate)
        assertEquals(date, Approximate(date, Approximation.Estimated).sortDate)
        assertEquals(date, Before(date).sortDate)
        assertEquals(date, After(date).sortDate)
        assertEquals(date, Between(date, PartialDate(1905)).sortDate)
        assertNull(Phrase("during the war").sortDate)
    }
}
