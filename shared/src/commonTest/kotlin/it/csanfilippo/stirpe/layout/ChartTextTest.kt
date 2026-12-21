package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.model.Approximation
import it.csanfilippo.stirpe.model.Event
import it.csanfilippo.stirpe.model.Family
import it.csanfilippo.stirpe.model.FamilyXref
import it.csanfilippo.stirpe.model.GenealogicalDate
import it.csanfilippo.stirpe.model.Individual
import it.csanfilippo.stirpe.model.IndividualXref
import it.csanfilippo.stirpe.model.PartialDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChartTextTest {

    private fun date(year: Int) = PartialDate(year, 3, 12)

    private fun individual(born: GenealogicalDate? = null, died: GenealogicalDate? = null, deceased: Boolean = died != null) =
        Individual(
            xref = IndividualXref("I1"),
            birth = born?.let { Event(it) },
            death = if (deceased) Event(died) else null,
        )

    @Test
    fun showsTheYearOfEachKindOfDate() {
        assertEquals("1901", ChartText.year(GenealogicalDate.Simple(date(1901))))
        assertEquals("c. 1901", ChartText.year(GenealogicalDate.Approximate(date(1901), Approximation.Estimated)))
        assertEquals("bef. 1901", ChartText.year(GenealogicalDate.Before(date(1901))))
        assertEquals("aft. 1901", ChartText.year(GenealogicalDate.After(date(1901))))
        assertEquals("1900/1905", ChartText.year(GenealogicalDate.Between(date(1900), date(1905))))
        assertEquals("1900", ChartText.year(GenealogicalDate.Between(PartialDate(1900, 1), PartialDate(1900, 6))))
        assertNull(ChartText.year(GenealogicalDate.Phrase("in the spring")))
        assertNull(ChartText.year(null))
    }

    @Test
    fun showsALifeSpanFromWhatIsKnown() {
        val born = GenealogicalDate.Simple(date(1901))
        val died = GenealogicalDate.Simple(date(1975))

        assertEquals("1901 – 1975", ChartText.lifeSpan(individual(born, died)))
        assertEquals("b. 1901", ChartText.lifeSpan(individual(born)))
        assertEquals("1901 – ?", ChartText.lifeSpan(individual(born, deceased = true)))
        assertEquals("d. 1975", ChartText.lifeSpan(individual(died = died)))
        assertEquals("", ChartText.lifeSpan(individual()))
        assertEquals("", ChartText.lifeSpan(individual(deceased = true)))
    }

    @Test
    fun labelsACoupleByItsLatestStage() {
        fun family(
            marriage: Int? = null,
            divorce: Int? = null,
            divorced: Boolean = divorce != null,
            engagement: Int? = null,
        ) = Family(
            xref = FamilyXref("F1"),
            spouses = listOf(IndividualXref("I1")),
            marriage = marriage?.let { Event(GenealogicalDate.Simple(PartialDate(it))) },
            divorce = if (divorced) Event(divorce?.let { GenealogicalDate.Simple(PartialDate(it)) }) else null,
            engagement = engagement?.let { Event(GenealogicalDate.Simple(PartialDate(it))) },
        )

        assertEquals("m. 1925", ChartText.coupleLabel(family(marriage = 1925)))
        assertEquals("div. 1950", ChartText.coupleLabel(family(marriage = 1925, divorce = 1950)))
        assertEquals("div.", ChartText.coupleLabel(family(marriage = 1925, divorced = true)))
        assertEquals("eng. 1924", ChartText.coupleLabel(family(engagement = 1924)))
        assertNull(ChartText.coupleLabel(family()))
        assertNull(ChartText.coupleLabel(family(marriage = null).copy(marriage = Event())))
    }
}
