package it.csanfilippo.stirpe.gedcom

import it.csanfilippo.stirpe.model.Approximation
import it.csanfilippo.stirpe.model.Child
import it.csanfilippo.stirpe.model.CoupleStatus
import it.csanfilippo.stirpe.model.Event
import it.csanfilippo.stirpe.model.GenealogicalDate
import it.csanfilippo.stirpe.model.IndividualXref
import it.csanfilippo.stirpe.model.PartialDate
import it.csanfilippo.stirpe.model.Pedigree
import it.csanfilippo.stirpe.model.PersonalName
import it.csanfilippo.stirpe.model.Sex
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GedcomReaderTest {

    private fun i(xref: String) = IndividualXref(xref)

    // Individuals

    @Test
    fun readsAnIndividual() {
        val result = read(
            "0 @I1@ INDI",
            "1 NAME Giuseppe /Russo/",
            "1 SEX M",
            "1 BIRT",
            "2 DATE 12 MAR 1901",
            "2 PLAC Agrigento, Sicilia, Italia",
            "1 DEAT Y",
            "1 NOTE Emigrated in 1925.",
            "2 CONT Came back after the",
            "2 CONC  war.",
        )

        val giuseppe = result.individual("I1")
        assertEquals(PersonalName("Giuseppe", "Russo"), giuseppe.name)
        assertEquals(Sex.Male, giuseppe.sex)
        assertEquals(
            Event(GenealogicalDate.Simple(PartialDate(1901, 3, 12)), "Agrigento, Sicilia, Italia"),
            giuseppe.birth,
        )
        assertEquals(Event(), giuseppe.death)
        assertEquals("Emigrated in 1925.\nCame back after the war.", giuseppe.note)
        assertTrue(result.report.problems.isEmpty())
        assertTrue(result.report.notKept.isEmpty())
    }

    @Test
    fun readsNamesInEveryShape() {
        val result = read(
            "0 @I1@ INDI", "1 NAME Maria Grazia  /Lo Bianco/",
            "0 @I2@ INDI", "1 NAME /Russo/",
            "0 @I3@ INDI", "1 NAME Giovanni",
            "0 @I4@ INDI", "1 NAME //", "2 GIVN Anna,Maria", "2 SURN Ferraro",
            "0 @I5@ INDI",
        )

        assertEquals(PersonalName("Maria Grazia", "Lo Bianco"), result.individual("I1").name)
        assertEquals(PersonalName(surname = "Russo"), result.individual("I2").name)
        assertEquals(PersonalName(given = "Giovanni"), result.individual("I3").name)
        assertEquals(PersonalName("Anna Maria", "Ferraro"), result.individual("I4").name)
        assertEquals(PersonalName(), result.individual("I5").name)
    }

    @Test
    fun readsANameWithoutSlashesFromItsParts() {
        val result = read(
            "0 @I1@ INDI", "1 NAME John Smith", "2 GIVN John", "2 SURN Smith",
            "0 @I2@ INDI", "1 NAME John Smith", "2 SURN Smith",
            "0 @I3@ INDI", "1 NAME Smith", "2 SURN Smith",
        )

        assertEquals(PersonalName("John", "Smith"), result.individual("I1").name)
        assertEquals(PersonalName("John", "Smith"), result.individual("I2").name)
        assertEquals(PersonalName(surname = "Smith"), result.individual("I3").name)
        assertTrue(result.report.notKept.isEmpty())
    }

    @Test
    fun reportsWhatANameCannotKeep() {
        val result = read(
            "0 @I1@ INDI", "1 NAME Bob /Smith/", "2 GIVN Robert", "2 SURN Smith",
            "0 @I2@ INDI", "1 NAME /Kovács/ János",
            "0 @I3@ INDI", "1 NAME Smith John", "2 SURN Smith",
            "0 @I4@ INDI", "1 NAME John /Smith/ Jr.",
        )

        assertEquals(PersonalName("Bob", "Smith"), result.individual("I1").name)
        assertEquals(PersonalName("János", "Kovács"), result.individual("I2").name)
        assertEquals(PersonalName("John", "Smith"), result.individual("I3").name)
        assertEquals(PersonalName("John", "Smith"), result.individual("I4").name)
        assertEquals(
            listOf(
                NotKept("INDI.NAME.GIVN", 1, HEADER_LINES + 3),
                NotKept("INDI.NAME (word order)", 2, HEADER_LINES + 6),
                NotKept("INDI.NAME.NSFX", 1, HEADER_LINES + 11),
            ),
            result.report.notKept,
        )
    }

    @Test
    fun readsNotesFromNoteRecordsInAnyOrder() {
        val result = read(
            "0 @I1@ INDI",
            "1 NOTE @N1@",
            "1 NOTE Second note.",
            "1 NOTE @N9@",
            "0 @N1@ NOTE First note,",
            "1 CONT on two lines.",
            "0 @N2@ NOTE Nobody refers to this one.",
            "0 @N1@ NOTE A second record with the same cross-reference.",
        )

        assertEquals("First note,\non two lines.\n\nSecond note.", result.individual("I1").note)
        assertEquals(
            listOf(
                LoadProblem(HEADER_LINES + 4, "Note @N9@ is not in the file; skipped."),
                LoadProblem(HEADER_LINES + 8, "Cross-reference @N1@ is used again; this record is skipped."),
            ),
            result.report.problems,
        )
        assertEquals(listOf(NotKept("NOTE", 1, HEADER_LINES + 7)), result.report.notKept)
    }

    @Test
    fun readsAnUnknownSexAsUnknown() {
        val result = read("0 @I1@ INDI", "1 SEX X")

        assertEquals(Sex.Unknown, result.individual("I1").sex)
        assertEquals(listOf("Sex \"X\" read as unknown."), result.problemMessages())
    }

    @Test
    fun keepsTheFirstOfRepeatedDataAndReportsTheRest() {
        val result = read(
            "0 @I1@ INDI",
            "1 NAME Giuseppe /Russo/",
            "1 NAME Peppino /Russo/",
            "1 BIRT",
            "2 DATE 1901",
            "1 BIRT",
            "2 DATE 1902",
        )

        assertEquals("Giuseppe", result.individual("I1").name.given)
        assertEquals(GenealogicalDate.Simple(PartialDate(1901)), result.individual("I1").birth?.date)
        assertEquals(
            listOf(NotKept("INDI.NAME (other names)", 1, HEADER_LINES + 3), NotKept("INDI.BIRT (repeated)", 1, HEADER_LINES + 6)),
            result.report.notKept,
        )
    }

    @Test
    fun skipsAnEventMarkedAsNotHappened() {
        val result = read(
            "0 @I1@ INDI", "1 DEAT N",
            "0 @F1@ FAM", "1 HUSB @I1@", "1 DIV N", "1 DIV", "2 DATE 1970",
        )

        assertNull(result.individual("I1").death)
        assertEquals(Event(GenealogicalDate.Simple(PartialDate(1970))), result.family("F1").divorce)
        assertEquals(
            listOf(
                "DEAT N is read as \"did not happen\", so the event is skipped.",
                "DIV N is read as \"did not happen\", so the event is skipped.",
            ),
            result.problemMessages(),
        )
        assertTrue(result.report.notKept.isEmpty())
    }

    @Test
    fun keepsDatesItDoesNotUnderstandAsText() {
        val result = read("0 @I1@ INDI", "1 BIRT", "2 DATE @#DJULIAN@ 1 JAN 1700", "1 DEAT", "2 DATE ABT 1760")

        assertEquals(GenealogicalDate.Phrase("@#DJULIAN@ 1 JAN 1700"), result.individual("I1").birth?.date)
        assertEquals(GenealogicalDate.Approximate(PartialDate(1760), Approximation.About), result.individual("I1").death?.date)
        assertEquals(listOf(HEADER_LINES + 3), result.report.problems.map { it.line })
    }

    // Families

    @Test
    fun readsAFamilyWithItsEventsInFileOrder() {
        val result = read(
            "0 @I1@ INDI", "0 @I2@ INDI", "0 @I3@ INDI", "0 @I4@ INDI",
            "0 @F1@ FAM",
            "1 WIFE @I2@",
            "1 HUSB @I1@",
            "1 CHIL @I4@",
            "1 CHIL @I3@",
            "1 ENGA",
            "2 DATE 1954",
            "1 MARR",
            "2 DATE 10 SEP 1955",
            "2 PLAC Torino",
            "1 EVEN",
            "2 TYPE Separation",
            "2 DATE 1972",
            "1 DIV Y",
            "1 ANUL",
        )

        val family = result.family("F1")
        assertEquals(listOf(i("I2"), i("I1")), family.spouses)
        assertEquals(listOf(Child(i("I4")), Child(i("I3"))), family.children)
        assertEquals(Event(GenealogicalDate.Simple(PartialDate(1954))), family.engagement)
        assertEquals(Event(GenealogicalDate.Simple(PartialDate(1955, 9, 10)), "Torino"), family.marriage)
        assertEquals(Event(GenealogicalDate.Simple(PartialDate(1972))), family.separation)
        assertEquals(Event(), family.divorce)
        assertEquals(CoupleStatus.Annulled, family.status)
        assertTrue(result.report.problems.isEmpty())
        assertTrue(result.report.notKept.isEmpty())
    }

    @Test
    fun readsEachChildsPedigreeFromTheIndividual() {
        val result = read(
            "0 @I1@ INDI",
            "1 FAMC @F1@",
            "2 PEDI birth",
            "1 FAMC @F2@",
            "2 PEDI adopted",
            "1 FAMC @F3@",
            "2 PEDI foster",
            "1 FAMC @F4@",
            "2 PEDI sealing",
            "0 @F1@ FAM", "1 CHIL @I1@",
            "0 @F2@ FAM", "1 CHIL @I1@",
            "0 @F3@ FAM", "1 CHIL @I1@",
            "0 @F4@ FAM", "1 CHIL @I1@",
        )

        assertEquals(
            listOf(Pedigree.Birth, Pedigree.Adopted, Pedigree.Foster, Pedigree.Birth),
            listOf("F1", "F2", "F3", "F4").map { result.family(it).children.single().pedigree },
        )
        assertEquals(listOf("Pedigree \"sealing\" is not one Stirpe knows; skipped."), result.problemMessages())
    }

    @Test
    fun readsAnAdoptionFromTheAdoptionEvent() {
        val result = read(
            "0 @I1@ INDI", "1 NAME Dad /Russo/",
            "0 @I2@ INDI", "1 NAME Mum /Russo/",
            "0 @I3@ INDI", "1 FAMC @F1@", "1 ADOP", "2 DATE 1950", "2 FAMC @F1@", "3 ADOP BOTH",
            // The family does not list I4, and only the adoption names it.
            "0 @I4@ INDI", "1 NAME Lia /Russo/", "1 ADOP", "2 FAMC @F1@",
            // Adopted by the husband only: the wife is a birth parent.
            "0 @I5@ INDI", "1 NAME Ugo /Russo/", "1 FAMC @F1@", "1 ADOP", "2 FAMC @F1@", "3 ADOP HUSB",
            // An adoption that names no family.
            "0 @I6@ INDI", "1 ADOP", "2 DATE 1960",
            "0 @F1@ FAM", "1 HUSB @I1@", "1 WIFE @I2@", "1 CHIL @I3@", "1 CHIL @I5@",
        )

        assertEquals(
            listOf(
                Child(i("I3"), Pedigree.Adopted),
                Child(i("I5"), Pedigree.Birth),
                Child(i("I4"), Pedigree.Adopted),
            ),
            result.family("F1").children,
        )
        assertEquals(
            listOf(
                "Lia Russo (@I4@) is listed as a child of family @F1@, which did not list them; added.",
                "In family @F1@, the relationship of Ugo Russo (@I5@) is \"adopted\" to the husband and \"birth\" to the wife. " +
                    "Stirpe keeps one relationship per family (birth, adopted or foster), so it was read as birth.",
            ),
            result.problemMessages(),
        )
        assertEquals(
            listOf(NotKept("INDI.ADOP.DATE", 1, HEADER_LINES + 8), NotKept("INDI.ADOP", 1, HEADER_LINES + 22)),
            result.report.notKept,
        )
    }

    @Test
    fun readsAPedigreeFromTheRelationshipToEachParent() {
        val result = read(
            "0 @I1@ INDI", "0 @I2@ INDI",
            "0 @I3@ INDI", "1 FAMC @F1@", "2 _FREL Foster", "2 _MREL Foster",
            "0 @I4@ INDI", "1 FAMC @F1@", "2 PEDI birth",
            "0 @F1@ FAM", "1 HUSB @I1@", "1 WIFE @I2@",
            "1 CHIL @I3@",
            "1 CHIL @I4@", "2 _FREL Adopted", "2 _MREL Adopted",
            "1 CHIL @I5@", "2 _FREL Natural", "2 _MREL Natural",
            "1 CHIL @I6@", "2 _FREL Step", "2 _MREL Natural",
            "1 CHIL @I7@", "2 _FREL Adopted", "2 _MREL Adopted",
            // Adopted by a stepmother: the husband, about whom nothing is said, is a birth parent.
            "1 CHIL @I9@", "2 _MREL Adopted",
            "0 @I5@ INDI", "0 @I6@ INDI", "0 @I7@ INDI", "0 @I9@ INDI",
            // A family with one parent: what the file says about that parent decides.
            "0 @I8@ INDI", "0 @F2@ FAM", "1 WIFE @I8@", "1 CHIL @I7@", "2 _MREL Adopted",
        )

        assertEquals(
            listOf(Pedigree.Foster, Pedigree.Birth, Pedigree.Birth, Pedigree.Birth, Pedigree.Adopted, Pedigree.Birth),
            result.family("F1").children.map { it.pedigree },
        )
        assertEquals(Pedigree.Adopted, result.family("F2").children.single().pedigree)
        assertEquals(
            listOf(
                "In family @F1@, @I4@ has pedigree \"birth\" but the relationship \"adopted\" to the parents; read as birth.",
                "In family @F1@, the relationship of @I6@ is \"step\" to the husband and \"natural\" to the wife. " +
                    "Stirpe keeps one relationship per family (birth, adopted or foster), so it was read as birth.",
                "In family @F1@, the relationship of @I9@ is \"birth\" to the husband and \"adopted\" to the wife. " +
                    "Stirpe keeps one relationship per family (birth, adopted or foster), so it was read as birth.",
            ),
            result.problemMessages(),
        )
        assertTrue(result.report.notKept.isEmpty())
    }

    @Test
    fun otherEventsAreNotKept() {
        val result = read("0 @I1@ INDI", "1 FAMS @F1@", "0 @F1@ FAM", "1 HUSB @I1@", "1 EVEN", "2 TYPE Emigration")

        assertNull(result.family("F1").separation)
        assertEquals(listOf("FAM.EVEN"), result.report.notKept.map { it.what })
    }

    // Repairs

    @Test
    fun addsLinksThatOnlyTheIndividualGives() {
        val result = read(
            "0 @I1@ INDI", "1 NAME Marco /Greco/", "1 FAMC @F1@",
            "0 @I2@ INDI", "1 FAMS @F1@",
            "0 @I3@ INDI", "1 FAMS @F1@",
            "0 @F1@ FAM", "1 HUSB @I2@",
        )

        assertEquals(listOf(i("I2"), i("I3")), result.family("F1").spouses)
        assertEquals(listOf(Child(i("I1"))), result.family("F1").children)
        assertTrue(result.hasProblem("Marco Greco (@I1@) is listed as a child of family @F1@, which did not list them; added."))
        assertTrue(result.hasProblem("@I3@ is listed as a spouse in family @F1@, which did not list them; added."))
    }

    @Test
    fun skipsLinksToRecordsThatAreNotInTheFile() {
        val result = read(
            "0 @I1@ INDI", "1 FAMS @F9@",
            "0 @F1@ FAM", "1 HUSB @I1@", "1 WIFE @I99@", "1 CHIL @I98@",
        )

        assertEquals(listOf(i("I1")), result.family("F1").spouses)
        assertEquals(
            listOf(HEADER_LINES + 2, HEADER_LINES + 5, HEADER_LINES + 6),
            result.report.problems.map { it.line },
        )
    }

    @Test
    fun skipsWhatWouldBreakAFamily() {
        val result = read(
            "0 @I1@ INDI", "0 @I2@ INDI", "0 @I3@ INDI", "0 @I4@ INDI",
            "0 @F1@ FAM",
            "1 HUSB @I1@",
            "1 WIFE @I2@",
            "1 HUSB @I3@",
            "1 WIFE @I2@",
            "1 CHIL @I4@",
            "1 CHIL @I4@",
            "1 CHIL @I1@",
        )

        assertEquals(listOf(i("I1"), i("I2")), result.family("F1").spouses)
        assertEquals(listOf(Child(i("I4"))), result.family("F1").children)
        assertEquals(4, result.report.problems.size)
    }

    @Test
    fun skipsRecordsWithoutOrWithARepeatedXrefAndEmptyFamilies() {
        val result = read(
            "0 @I1@ INDI", "1 NAME First",
            "0 @I1@ INDI", "1 NAME Second",
            "0 @F1@ INDI",
            "0 @F1@ FAM", "1 CHIL @I1@",
            "0 INDI", "1 NAME Nobody",
            "0 @F2@ FAM", "1 MARR",
        )

        assertEquals(listOf("First", null), result.tree.individuals.map { it.name.given })
        assertNull(result.tree.family(it.csanfilippo.stirpe.model.FamilyXref("F1")))
        assertNull(result.tree.family(it.csanfilippo.stirpe.model.FamilyXref("F2")))
        assertTrue(result.hasProblem("Cross-reference @I1@ is used again"))
        assertTrue(result.hasProblem("Cross-reference @F1@ is used again"))
        assertTrue(result.hasProblem("INDI record without a cross-reference"))
        assertTrue(result.hasProblem("Family @F2@ has no members"))
    }

    @Test
    fun breaksALoopOfDescent() {
        val result = read(
            "0 @I1@ INDI", "1 NAME Loop /One/",
            "0 @I2@ INDI", "1 NAME Loop /Two/",
            "0 @F1@ FAM", "1 HUSB @I1@", "1 CHIL @I2@",
            "0 @F2@ FAM", "1 HUSB @I2@", "1 CHIL @I1@",
        )

        assertEquals(listOf("Loop One"), result.tree.parents(i("I2")).map { it.name.fullName })
        assertTrue(result.tree.parents(i("I1")).isEmpty())
        assertEquals(
            listOf("Family @F2@ would make Loop One (@I1@) their own ancestor; that child link is skipped."),
            result.problemMessages(),
        )
    }

    @Test
    fun breaksEveryLoopAndKeepsTheOtherLinks() {
        val result = read(
            "0 @I1@ INDI", "0 @I2@ INDI", "0 @I3@ INDI", "0 @I4@ INDI", "0 @I5@ INDI", "0 @I6@ INDI",
            // Three generations that loop: I1 → I2 → I3 → I1.
            "0 @F1@ FAM", "1 HUSB @I1@", "1 CHIL @I2@",
            "0 @F2@ FAM", "1 HUSB @I2@", "1 CHIL @I3@",
            "0 @F3@ FAM", "1 HUSB @I3@", "1 CHIL @I1@",
            // A mother who is also her son's daughter: I5 → I6 → I5.
            "0 @F4@ FAM", "1 HUSB @I4@", "1 WIFE @I5@", "1 CHIL @I6@",
            "0 @F5@ FAM", "1 HUSB @I6@", "1 CHIL @I5@",
            // A couple who are both children of their own child: one link breaks the loop through both.
            "0 @I7@ INDI", "0 @I8@ INDI", "0 @I9@ INDI",
            "0 @F6@ FAM", "1 HUSB @I8@", "1 WIFE @I9@", "1 CHIL @I7@",
            "0 @F7@ FAM", "1 HUSB @I7@", "1 CHIL @I8@", "1 CHIL @I9@",
        )

        val tree = result.tree
        assertEquals(listOf(i("I1")), tree.parents(i("I2")).map { it.xref })
        assertEquals(listOf(i("I2")), tree.parents(i("I3")).map { it.xref })
        assertTrue(tree.parents(i("I1")).isEmpty())
        assertEquals(listOf(i("I6")), tree.parents(i("I5")).map { it.xref })
        assertTrue(tree.parents(i("I6")).isEmpty())
        assertEquals(listOf(i("I4"), i("I5")), result.family("F4").spouses)
        assertTrue(tree.parents(i("I7")).isEmpty())
        assertEquals(listOf(i("I7")), tree.parents(i("I9")).map { it.xref })
        assertEquals(
            listOf(
                LoadProblem(HEADER_LINES + 15, "Family @F3@ would make @I1@ their own ancestor; that child link is skipped."),
                LoadProblem(HEADER_LINES + 19, "Family @F4@ would make @I6@ their own ancestor; that child link is skipped."),
                LoadProblem(HEADER_LINES + 29, "Family @F6@ would make @I7@ their own ancestor; that child link is skipped."),
            ),
            result.report.problems,
        )
    }

    // The file as a whole

    @Test
    fun reportsDataItDoesNotKeepByKind() {
        val result = read(
            "0 @I1@ INDI",
            "1 BIRT",
            "2 DATE 1901",
            "2 SOUR @S1@",
            "1 BURI",
            "1 OCCU Stonemason",
            "0 @I2@ INDI",
            "1 BURI",
            "0 @S1@ SOUR",
            "1 TITL Parish register",
            "0 @F1@ FAM", "1 HUSB @I1@", "1 NOTE Married in church.",
        )

        assertEquals(
            listOf(
                NotKept("INDI.BIRT.SOUR", 1, HEADER_LINES + 4),
                NotKept("INDI.BURI", 2, HEADER_LINES + 5),
                NotKept("INDI.OCCU", 1, HEADER_LINES + 6),
                NotKept("SOUR", 1, HEADER_LINES + 9),
                NotKept("FAM.NOTE", 1, HEADER_LINES + 13),
            ),
            result.report.notKept,
        )
    }

    @Test
    fun reportsTheVersionAndWarnsAboutOthers() {
        val gedcom7 = "0 HEAD\n1 GEDC\n2 VERS 7.0\n0 @I1@ INDI\n0 TRLR".encodeToByteArray()

        assertEquals("5.5.1", read().report.gedcomVersion)
        assertEquals("7.0", GedcomReader.read(gedcom7).report.gedcomVersion)
        assertTrue(GedcomReader.read(gedcom7).hasProblem("The file is GEDCOM 7.0."))
    }

    @Test
    fun reportsAFileThatIsCutOffOrNotGedcom() {
        val cutOff = GedcomReader.read("0 HEAD\n1 CHAR UTF-8\n0 @I1@ INDI\n1 NAME Giuseppe".encodeToByteArray())
        val notGedcom = GedcomReader.read("Dear diary,\ntoday I found my great-grandfather.".encodeToByteArray())

        assertEquals("Giuseppe", cutOff.individual("I1").name.given)
        assertTrue(cutOff.hasProblem("does not end with a TRLR record"))
        assertTrue(notGedcom.tree.individuals.isEmpty())
        assertTrue(notGedcom.hasProblem("contains no GEDCOM records"))
    }

    @Test
    fun neverFailsWhateverTheBytes() {
        val random = Random(20261221)
        repeat(300) {
            GedcomReader.read(ByteArray(random.nextInt(0, 400)) { random.nextInt(256).toByte() })
        }
        val lines = listOf(
            "0 @I1@ INDI", "1 NAME A /B/", "1 FAMC @F1@", "1 FAMS @F2@", "2 PEDI adopted", "1 BIRT", "2 DATE BET 1900 AND",
            "0 @I2@ INDI", "1 FAMS @F1@", "1 FAMC @F2@", "0 @F1@ FAM", "1 HUSB @I2@", "1 CHIL @I1@", "1 CHIL @I2@",
            "0 @F2@ FAM", "1 WIFE @I1@", "1 CHIL @I2@", "3 CONC x", "1 CONT y", "0 @N1@ NOTE", "0 TRLR",
        )
        repeat(300) {
            val shuffled = List(random.nextInt(0, 30)) { lines[random.nextInt(lines.size)] }
            GedcomReader.read(shuffled.joinToString("\n").encodeToByteArray())
        }
    }
}
