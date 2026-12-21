package it.csanfilippo.stirpe.gedcom

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GedcomLinesTest {

    private val report = ReportBuilder()

    private fun parse(text: String) = parseGedcomLines(text, report)

    private fun problems() = report.build("UTF-8", null).problems

    @Test
    fun readsLevelsXrefsTagsAndValues() {
        val records = parse("0 @I1@ INDI\n1 NAME Giovanni /Rossi/\n2 GIVN Giovanni\n1 SEX M\n0 TRLR")

        assertEquals(listOf("INDI", "TRLR"), records.map { it.tag })
        val individual = records[0]
        assertEquals("I1", individual.xref)
        assertNull(individual.value)
        assertEquals(listOf("NAME", "SEX"), individual.children.map { it.tag })
        assertEquals("Giovanni /Rossi/", individual.child("NAME")?.value)
        assertEquals(listOf("GIVN"), individual.child("NAME")?.children?.map { it.tag })
        assertEquals(listOf(1, 2, 4), listOf(individual.line, individual.child("NAME")!!.line, individual.child("SEX")!!.line))
        assertTrue(problems().isEmpty())
    }

    @Test
    fun acceptsAnyLineEndingLeadingWhitespaceAndTabs() {
        val records = parse("0 HEAD\r\n  1 CHAR UTF-8\r\t1 SOUR\tStirpe\n0 TRLR\n")

        assertEquals(listOf("HEAD", "TRLR"), records.map { it.tag })
        assertEquals("UTF-8", records[0].child("CHAR")?.value)
        assertEquals("Stirpe", records[0].child("SOUR")?.value)
        assertTrue(problems().isEmpty())
    }

    @Test
    fun upperCasesTags() {
        val records = parse("0 @I1@ indi\n1 name Giovanni")

        assertEquals("INDI", records[0].tag)
        assertEquals("NAME", records[0].children[0].tag)
    }

    @Test
    fun joinsContinuationLines() {
        val records = parse("0 @N1@ NOTE First line\n1 CONT second\n1 CONC  line\n1 CONT\n1 CONT fourth")

        assertEquals("First line\nsecond line\n\nfourth", records[0].value)
        assertTrue(records[0].children.isEmpty())
    }

    @Test
    fun keepsSpacesInsideValuesAndUnescapesDoubleAt() {
        val records = parse("0 @I1@ INDI\n1 NOTE a  b \n1 EMAIL info@@example.org")

        assertEquals("a  b ", records[0].children[0].value)
        assertEquals("info@example.org", records[0].children[1].value)
    }

    @Test
    fun skipsLinesThatAreNotGedcom() {
        val records = parse("0 @I1@ INDI\nthis is not GEDCOM\n1 SEX M")

        assertEquals(listOf("SEX"), records[0].children.map { it.tag })
        assertEquals(listOf(2), problems().map { it.line })
    }

    @Test
    fun readsALineThatSkipsLevelsAsOneLevelDeeper() {
        val records = parse("0 @I1@ INDI\n1 NAME Elena\n3 NOTE deep")

        assertEquals("NOTE", records[0].child("NAME")?.children?.single()?.tag)
        assertEquals(listOf(LoadProblem(3, "Level 3 skips a level; read as level 2.")), problems())
    }

    @Test
    fun skipsLinesBeforeTheFirstRecord() {
        val records = parse("1 NAME stray\n0 HEAD")

        assertEquals(listOf("HEAD"), records.map { it.tag })
        assertEquals(listOf(1), problems().map { it.line })
    }

    @Test
    fun countsBlankLinesInLineNumbers() {
        val records = parse("0 HEAD\n\n0 TRLR")

        assertEquals(3, records[1].line)
    }
}
