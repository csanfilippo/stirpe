package it.csanfilippo.stirpe.gedcom

import it.csanfilippo.stirpe.model.Approximation
import it.csanfilippo.stirpe.model.CoupleStatus
import it.csanfilippo.stirpe.model.Event
import it.csanfilippo.stirpe.model.FamilyXref
import it.csanfilippo.stirpe.model.GenealogicalDate
import it.csanfilippo.stirpe.model.IndividualXref
import it.csanfilippo.stirpe.model.PartialDate
import it.csanfilippo.stirpe.model.Pedigree
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTimedValue

class GedcomFixturesTest {

    private fun fixture(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/gedcom/$name")) { "No fixture $name" }.use { it.readBytes() }

    private fun i(xref: String) = IndividualXref(xref)

    private fun f(xref: String) = FamilyXref(xref)

    @Test
    fun threeGenerationsReadsCleanly() {
        val result = GedcomReader.read(fixture("three-generations.ged"))
        val tree = result.tree

        assertEquals(emptyList(), result.report.problems)
        assertEquals("UTF-8", result.report.characterSet)
        assertEquals("5.5.1", result.report.gedcomVersion)
        assertEquals(10, tree.individuals.size)
        assertEquals(5, tree.families.size)
        assertEquals(
            listOf(
                NotKept("SUBM", 1, 9),
                NotKept("INDI.BURI", 1, 39),
                NotKept("FAM._UID", 1, 120),
                NotKept("SOUR", 1, 137),
            ),
            result.report.notKept,
        )

        // Giuseppe married Maria Grazia in 1925 (annulled), then Rosalia in 1946.
        val giuseppe = i("I3")
        assertEquals(listOf("F2", "F3"), tree.familiesAsSpouse(giuseppe).map { it.xref.value })
        assertEquals(listOf("Maria Grazia Caruso", "Rosalia Mancuso"), tree.spouses(giuseppe).map { it.name.fullName })
        assertEquals(listOf("Nicolò", "Lucia", "Agata", "Saverio"), tree.children(giuseppe).map { it.name.given })
        assertEquals(listOf("Salvatore", "Concetta"), tree.parents(giuseppe).map { it.name.given })
        assertEquals(
            "Emigrated to Torino in 1925 and came back after the war.\nWorked as a stonemason.",
            tree.individual(giuseppe)?.note,
        )
        assertEquals(CoupleStatus.Annulled, tree.family(f("F2"))?.status)
        assertEquals(CoupleStatus.Married, tree.family(f("F3"))?.status)

        // Nicolò's marriage: engaged, married, separated, divorced.
        val f5 = tree.family(f("F5"))!!
        assertEquals(CoupleStatus.Divorced, f5.status)
        assertEquals(Event(GenealogicalDate.Simple(PartialDate(1955, 9, 10)), "Torino, Piemonte, Italia"), f5.marriage)
        assertEquals(Event(GenealogicalDate.Simple(PartialDate(1972))), f5.separation)

        // Saverio was born to unknown parents (F4) and adopted by Giuseppe and Rosalia (F3).
        assertEquals(
            listOf("F3" to Pedigree.Adopted, "F4" to Pedigree.Birth),
            tree.familiesAsChild(i("I9")).map { family -> family.xref.value to family.children.single { it.individual == i("I9") }.pedigree },
        )
        assertEquals(listOf("Nicolò", "Lucia"), tree.halfSiblings(i("I8")).map { it.name.given })

        // One of every kind of date.
        assertEquals(
            listOf(
                GenealogicalDate.Simple(PartialDate(1871, 2, 3)),
                GenealogicalDate.Simple(PartialDate(1875)),
                GenealogicalDate.Simple(PartialDate(1901, 3, 12)),
                GenealogicalDate.Between(PartialDate(1900), PartialDate(1905)),
                GenealogicalDate.Before(PartialDate(1910)),
                GenealogicalDate.Simple(PartialDate(1926)),
                GenealogicalDate.Simple(PartialDate(1929, 3)),
                GenealogicalDate.Approximate(PartialDate(1948), Approximation.Estimated),
                GenealogicalDate.Phrase("during the war"),
                GenealogicalDate.After(PartialDate(1930)),
            ),
            tree.individuals.map { it.birth?.date },
        )
        assertEquals(GenealogicalDate.Approximate(PartialDate(1940)), tree.individual(i("I1"))?.death?.date)
        assertEquals(Event(), tree.individual(i("I2"))?.death)
        assertEquals("Born in Palermo; moved to Agrigento as a child.", tree.individual(i("I5"))?.note)
    }

    @Test
    fun theSameNamesReadAlikeInEveryCharacterSet() {
        val allNames = listOf("Nicolò", "José", "François", "Jürgen", "Łucja", "Thị")
        val files = listOf(
            "names-utf8.ged" to "UTF-8",
            "names-utf16.ged" to "UTF-16",
            "names-windows1252.ged" to "Windows-1252",
            "names-ansel.ged" to "ANSEL",
        )

        for ((file, characterSet) in files) {
            val result = GedcomReader.read(fixture(file))
            val expected = if (characterSet == "Windows-1252") allNames.take(4) else allNames

            assertEquals(characterSet, result.report.characterSet, file)
            assertEquals(expected, result.tree.individuals.map { it.name.given }, file)
            assertEquals(emptyList(), result.report.problems, file)
        }
        val ansel = GedcomReader.read(fixture("names-ansel.ged")).tree.individuals.map { it.name.fullName }
        assertEquals(listOf("Łucja Kałęcka", "Thị Ngộ"), ansel.takeLast(2))
    }

    @Test
    fun aMessyFileIsReadAndEveryProblemReported() {
        val result = GedcomReader.read(fixture("messy.ged"))
        val tree = result.tree

        assertEquals(listOf("I1", "I2", "I3", "I4", "I5", "I6"), tree.individuals.map { it.xref.value })
        assertEquals(listOf("F1", "F2", "F3"), tree.families.map { it.xref.value })
        assertEquals(listOf(i("I1"), i("I2")), tree.family(f("F1"))?.spouses)
        assertEquals(listOf("Marco"), tree.children(i("I1")).map { it.name.given })
        assertEquals("Teresa", tree.individual(i("I2"))?.name?.given)

        val expected = listOf(
            "Sex \"X\" read as unknown.",
            "Date \"31 FEB 1900\" kept as text",
            "Date \"INT 1960 (from the gravestone)\" kept as text",
            "Note @N9@ is not in the file",
            "Not a GEDCOM line; skipped: \"this line is not GEDCOM\"",
            "refers to family @F9@",
            "Cross-reference @I2@ is used again",
            "INDI record without a cross-reference",
            "Marco Greco (@I3@) is listed as a child of family @F1@, which did not list them; added.",
            "Level 3 skips a level",
            "has more than two spouses; Elena Greco (@I4@) is skipped.",
            "refers to @I99@",
            "lists Pietro Greco (@I1@) as both spouse and child",
            "would make Loop One (@I5@) their own ancestor",
            "Family @F4@ has no members",
            "does not end with a TRLR record",
        )
        for (fragment in expected) assertTrue(result.hasProblem(fragment), "Missing problem: $fragment")
        assertEquals(expected.size, result.report.problems.size, result.problemMessages().joinToString("\n"))
        assertEquals(listOf("INDI.OCCU", "INDI.NAME.NOTE"), result.report.notKept.map { it.what })
    }

    @Test
    fun aFileCutOffAnywhereStillReads() {
        val bytes = fixture("three-generations.ged")
        for (end in 0..bytes.size) {
            val result = GedcomReader.read(bytes.copyOf(end))
            assertTrue(result.tree.individuals.size <= 10)
        }
    }

    @Test
    fun aLargeFileReadsQuickly() {
        val individuals = 20_000
        val text = buildString {
            append("0 HEAD\n1 GEDC\n2 VERS 5.5.1\n1 CHAR UTF-8\n")
            for (n in 1..individuals) {
                append("0 @I$n@ INDI\n1 NAME Given$n /Surname${n % 500}/\n1 SEX ${if (n % 2 == 0) "F" else "M"}\n")
                append("1 BIRT\n2 DATE ${1 + n % 28} MAR ${1700 + n % 300}\n2 PLAC Agrigento, Sicilia, Italia\n")
            }
            // Spouses from the first half, two children each from the second half.
            for (j in 0 until individuals / 4) {
                append("0 @F$j@ FAM\n1 HUSB @I${2 * j + 1}@\n1 WIFE @I${2 * j + 2}@\n")
                append("1 CHIL @I${individuals / 2 + 2 * j + 1}@\n1 CHIL @I${individuals / 2 + 2 * j + 2}@\n1 MARR\n2 DATE ${1700 + j % 300}\n")
            }
            append("0 TRLR\n")
        }.encodeToByteArray()

        val (result, took) = measureTimedValue { GedcomReader.read(text) }

        assertEquals(individuals, result.tree.individuals.size)
        assertEquals(individuals / 4, result.tree.families.size)
        assertEquals(emptyList(), result.report.problems)
        println("Read ${individuals} individuals (${text.size / 1024} KiB) in $took")
        assertTrue(took < 10.seconds, "Reading took $took")
    }

    @Test
    fun aLargeFileWithALoopReadsQuickly() {
        // One line of descent, 20,000 generations long, whose last individual is also the first one's parent.
        val individuals = 20_000
        val text = buildString {
            append("0 HEAD\n1 GEDC\n2 VERS 5.5.1\n1 CHAR UTF-8\n")
            for (n in 1..individuals) append("0 @I$n@ INDI\n1 NAME Given$n /Russo/\n")
            for (n in 1 until individuals) append("0 @F$n@ FAM\n1 HUSB @I$n@\n1 CHIL @I${n + 1}@\n")
            append("0 @F0@ FAM\n1 HUSB @I$individuals@\n1 CHIL @I1@\n0 TRLR\n")
        }.encodeToByteArray()

        val (result, took) = measureTimedValue { GedcomReader.read(text) }

        assertEquals(individuals - 1, result.tree.ancestors(IndividualXref("I$individuals")).size)
        assertEquals(
            listOf("Family @F0@ would make Given1 Russo (@I1@) their own ancestor; that child link is skipped."),
            result.report.problems.map { it.message },
        )
        println("Read ${individuals} individuals with a loop in $took")
        assertTrue(took < 10.seconds, "Reading took $took")
    }
}
