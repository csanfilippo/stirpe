package it.csanfilippo.stirpe.ui

import it.csanfilippo.stirpe.gedcom.LoadReport
import it.csanfilippo.stirpe.model.Approximation
import it.csanfilippo.stirpe.model.Child
import it.csanfilippo.stirpe.model.Event
import it.csanfilippo.stirpe.model.Family
import it.csanfilippo.stirpe.model.FamilyTree
import it.csanfilippo.stirpe.model.FamilyXref
import it.csanfilippo.stirpe.model.GenealogicalDate
import it.csanfilippo.stirpe.model.Individual
import it.csanfilippo.stirpe.model.IndividualXref
import it.csanfilippo.stirpe.model.PartialDate
import it.csanfilippo.stirpe.model.Pedigree
import it.csanfilippo.stirpe.model.PersonalName
import it.csanfilippo.stirpe.model.Sex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IndividualDetailsTest {

    private fun i(xref: String) = IndividualXref(xref)

    private fun person(xref: String, given: String?, surname: String?, sex: Sex = Sex.Unknown, birth: Event? = null, death: Event? = null, note: String? = null) =
        Individual(i(xref), PersonalName(given, surname), sex, birth, death, note)

    private fun year(year: Int) = GenealogicalDate.Simple(PartialDate(year))

    private val tree = FamilyTree.of(
        listOf(
            person("dad", "Giuseppe", "Russo", Sex.Male),
            person("mum", "Rosa", "Greco", Sex.Female),
            person(
                "me", "Anna", "Russo", Sex.Female,
                birth = Event(GenealogicalDate.Simple(PartialDate(1930, 3, 12)), "Palermo"),
                death = Event(),
                note = "Taught in Turin.",
            ),
            person("sister", "Lucia", "Russo", Sex.Female, birth = Event(year(1932))),
            person("half", "Pietro", "Russo", Sex.Male),
            person("stepmum", "Carla", null, Sex.Female),
            person("fosterDad", null, null, Sex.Male),
            person("husband", "Marco", "Bianchi", Sex.Male, birth = Event(year(1925)), death = Event(year(1990))),
            person("son", "Paolo", "Bianchi", Sex.Male),
            person("adopted", "Sara", "Bianchi", Sex.Female),
            person("late", "Elena", "Bianchi", Sex.Female),
        ),
        listOf(
            Family(FamilyXref("F1"), listOf(i("dad"), i("mum")), listOf(Child(i("me")), Child(i("sister")))),
            Family(FamilyXref("F2"), listOf(i("dad"), i("stepmum")), listOf(Child(i("half")))),
            Family(FamilyXref("F3"), listOf(i("fosterDad")), listOf(Child(i("me"), Pedigree.Foster))),
            Family(
                FamilyXref("F4"), listOf(i("husband"), i("me")),
                listOf(Child(i("son")), Child(i("adopted"), Pedigree.Adopted)),
                marriage = Event(GenealogicalDate.Simple(PartialDate(1952, 6)), "Torino"),
                divorce = Event(year(1970)),
            ),
            Family(FamilyXref("F5"), listOf(i("me")), listOf(Child(i("late")))),
        ),
    )

    private val details = IndividualDetails.of(tree, i("me"))!!

    @Test
    fun describesTheIndividual() {
        assertEquals("Anna Russo", details.name)
        assertEquals("Female", details.sex)
        assertEquals(listOf("Born" to "12 March 1930, Palermo", "Died" to "date unknown"), details.facts)
        assertEquals("Taught in Turin.", details.note)
    }

    @Test
    fun listsBirthAndOtherParents() {
        assertEquals(listOf("Parents", "Foster parents"), details.parents.map { it.title })
        assertEquals(listOf("Giuseppe Russo", "Rosa Greco"), details.parents[0].parents.map { it.name })
        assertEquals(listOf("(no name)"), details.parents[1].parents.map { it.name })
    }

    @Test
    fun listsEachFamilyWithItsEventsAndChildren() {
        val (marriage, alone) = details.families
        assertEquals(Relative(i("husband"), "Marco Bianchi", "1925 – 1990"), marriage.spouse)
        assertEquals(listOf("Married" to "June 1952, Torino", "Divorced" to "1970"), marriage.events)
        assertEquals(listOf("Paolo Bianchi" to "", "Sara Bianchi" to "adopted"), marriage.children.map { it.name to it.lifeSpan })
        assertNull(alone.spouse)
        assertEquals(listOf("Elena Bianchi"), alone.children.map { it.name })
    }

    @Test
    fun listsSiblingsAndHalfSiblingsApart() {
        assertEquals(listOf(Relative(i("sister"), "Lucia Russo", "b. 1932")), details.siblings)
        assertEquals(listOf("Pietro Russo"), details.halfSiblings.map { it.name })
    }

    @Test
    fun hasNoDetailsForSomeoneWhoIsNotInTheTree() {
        assertNull(IndividualDetails.of(tree, i("nobody")))
    }

    @Test
    fun writesEveryKindOfDateInFull() {
        val march = PartialDate(1901, 3)
        assertEquals("12 March 1901", DetailText.date(GenealogicalDate.Simple(PartialDate(1901, 3, 12))))
        assertEquals("about March 1901", DetailText.date(GenealogicalDate.Approximate(march)))
        assertEquals("calculated 1901", DetailText.date(GenealogicalDate.Approximate(PartialDate(1901), Approximation.Calculated)))
        assertEquals("estimated 1901", DetailText.date(GenealogicalDate.Approximate(PartialDate(1901), Approximation.Estimated)))
        assertEquals("before March 1901", DetailText.date(GenealogicalDate.Before(march)))
        assertEquals("after March 1901", DetailText.date(GenealogicalDate.After(march)))
        assertEquals("between 1900 and 1905", DetailText.date(GenealogicalDate.Between(PartialDate(1900), PartialDate(1905))))
        assertEquals("during the war", DetailText.date(GenealogicalDate.Phrase("during the war")))
        assertEquals("Palermo", DetailText.event(Event(place = "Palermo")))
    }

    @Test
    fun writesTheReportInSentences() {
        val report = LoadReport("ANSEL", null, emptyList(), emptyList())
        val document = Document("one.ged", FamilyTree.of(listOf(person("x", "Solo", null)), emptyList()), report)
        assertEquals("Read 1 individual and 0 families. Character set ANSEL, no GEDCOM version declared.", ReportText.summary(document))
        assertEquals("Read 11 individuals and 5 families. Character set UTF-8, GEDCOM 5.5.",
            ReportText.summary(Document("all.ged", tree, report.copy(characterSet = "UTF-8", gedcomVersion = "5.5"))))
        assertEquals("Line 12: Bad date", ReportText.problem(12, "Bad date"))
        assertEquals("No trailer", ReportText.problem(null, "No trailer"))
        assertEquals("INDI.BURI, at line 40", ReportText.notKept("INDI.BURI", 1, 40))
        assertEquals("INDI.BURI, 3 times, first at line 40", ReportText.notKept("INDI.BURI", 3, 40))
    }
}
