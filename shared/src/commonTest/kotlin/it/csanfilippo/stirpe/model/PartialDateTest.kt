package it.csanfilippo.stirpe.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PartialDateTest {

    @Test
    fun acceptsYearMonthAndDayPrecision() {
        assertEquals(PartialDate(1901, null, null), PartialDate(1901))
        assertEquals(3, PartialDate(1901, 3).month)
        assertEquals(12, PartialDate(1901, 3, 12).day)
    }

    @Test
    fun rejectsInvalidParts() {
        assertFailsWith<IllegalArgumentException> { PartialDate(0) }
        assertFailsWith<IllegalArgumentException> { PartialDate(10_000) }
        assertFailsWith<IllegalArgumentException> { PartialDate(1901, 0) }
        assertFailsWith<IllegalArgumentException> { PartialDate(1901, 13) }
        assertFailsWith<IllegalArgumentException> { PartialDate(1901, null, 12) }
        assertFailsWith<IllegalArgumentException> { PartialDate(1901, 1, 0) }
        assertFailsWith<IllegalArgumentException> { PartialDate(1901, 4, 31) }
    }

    @Test
    fun februaryFollowsGregorianLeapYears() {
        PartialDate(2000, 2, 29)
        PartialDate(1904, 2, 29)
        assertFailsWith<IllegalArgumentException> { PartialDate(1900, 2, 29) }
        assertFailsWith<IllegalArgumentException> { PartialDate(1901, 2, 29) }
    }

    @Test
    fun lessPreciseDatesSortFirstWithinTheirPeriod() {
        val dates = listOf(
            PartialDate(1902),
            PartialDate(1901, 4),
            PartialDate(1901, 3, 12),
            PartialDate(1901, 3),
            PartialDate(1901),
        )

        assertEquals(
            listOf(
                PartialDate(1901),
                PartialDate(1901, 3),
                PartialDate(1901, 3, 12),
                PartialDate(1901, 4),
                PartialDate(1902),
            ),
            dates.sorted(),
        )
    }

    @Test
    fun firstAndLastDayCoverTheWholePeriod() {
        assertEquals(19000101, PartialDate(1900).firstDay)
        assertEquals(19001231, PartialDate(1900).lastDay)
        assertEquals(19000228, PartialDate(1900, 2).lastDay)
        assertEquals(20000229, PartialDate(2000, 2).lastDay)
        assertEquals(19010312, PartialDate(1901, 3, 12).firstDay)
        assertEquals(19010312, PartialDate(1901, 3, 12).lastDay)
    }
}
