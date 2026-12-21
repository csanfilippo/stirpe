package it.csanfilippo.stirpe.gedcom

import it.csanfilippo.stirpe.model.Approximation
import it.csanfilippo.stirpe.model.GenealogicalDate
import it.csanfilippo.stirpe.model.GenealogicalDate.After
import it.csanfilippo.stirpe.model.GenealogicalDate.Approximate
import it.csanfilippo.stirpe.model.GenealogicalDate.Before
import it.csanfilippo.stirpe.model.GenealogicalDate.Between
import it.csanfilippo.stirpe.model.GenealogicalDate.Phrase
import it.csanfilippo.stirpe.model.GenealogicalDate.Simple
import it.csanfilippo.stirpe.model.PartialDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GedcomDatesTest {

    private fun understood(value: String): GenealogicalDate {
        val read = GedcomDates.read(value)!!
        assertNull(read.problem, "\"$value\" should be understood")
        return read.date
    }

    @Test
    fun readsDatesAtEachPrecision() {
        assertEquals(Simple(PartialDate(1901, 3, 12)), understood("12 MAR 1901"))
        assertEquals(Simple(PartialDate(1901, 3)), understood("MAR 1901"))
        assertEquals(Simple(PartialDate(1901)), understood("1901"))
        assertEquals(Simple(PartialDate(812)), understood("812"))
    }

    @Test
    fun acceptsCommonVariants() {
        val expected = Simple(PartialDate(1901, 3, 12))

        assertEquals(expected, understood("12 mar 1901"))
        assertEquals(expected, understood("12 March 1901"))
        assertEquals(expected, understood("  12   MAR  1901 "))
        assertEquals(expected, understood("@#DGREGORIAN@ 12 MAR 1901"))
    }

    @Test
    fun readsQualifiers() {
        val year = PartialDate(1900)

        assertEquals(Approximate(year, Approximation.About), understood("ABT 1900"))
        assertEquals(Approximate(year, Approximation.About), understood("Abt. 1900"))
        assertEquals(Approximate(year, Approximation.About), understood("circa 1900"))
        assertEquals(Approximate(year, Approximation.About), understood("c. 1900"))
        assertEquals(Approximate(year, Approximation.Calculated), understood("CAL 1900"))
        assertEquals(Approximate(year, Approximation.Estimated), understood("EST 1900"))
        assertEquals(Before(year), understood("BEF 1900"))
        assertEquals(Before(year), understood("before 1900"))
        assertEquals(After(PartialDate(1900, 6, 1)), understood("AFT 1 JUN 1900"))
        assertEquals(Between(year, PartialDate(1910)), understood("BET 1900 AND 1910"))
        assertEquals(Between(PartialDate(1900, 3), year), understood("between MAR 1900 and 1900"))
    }

    @Test
    fun readsPhrasesInParentheses() {
        assertEquals(Phrase("during the war"), understood("(during the war)"))
        assertNull(GedcomDates.read("( )"))
    }

    @Test
    fun keepsOtherFormsAsTextAndSaysWhy() {
        val cases = listOf(
            "@#DJULIAN@ 1 JAN 1700" to "Gregorian",
            "FROM 1900 TO 1910" to "periods",
            "INT 1900 (from a letter)" to "interpreted",
            "1699/00" to "not a date Stirpe understands",
            "31 FEB 1900" to "not a date Stirpe understands",
            "BET 1910 AND 1900" to "not a date Stirpe understands",
            "44 B.C." to "not a date Stirpe understands",
            "sometime" to "not a date Stirpe understands",
        )
        for ((value, reason) in cases) {
            val read = GedcomDates.read(value)!!
            assertEquals(Phrase(value), read.date)
            assertTrue(read.problem.orEmpty().contains(reason), "\"$value\": ${read.problem}")
        }
    }

    @Test
    fun aBlankValueIsNoDate() {
        assertNull(GedcomDates.read("   "))
    }
}
