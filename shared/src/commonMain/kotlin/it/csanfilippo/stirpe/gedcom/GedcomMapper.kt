package it.csanfilippo.stirpe.gedcom

import it.csanfilippo.stirpe.model.Child
import it.csanfilippo.stirpe.model.Event
import it.csanfilippo.stirpe.model.Family
import it.csanfilippo.stirpe.model.FamilyTree
import it.csanfilippo.stirpe.model.FamilyXref
import it.csanfilippo.stirpe.model.GenealogicalDate
import it.csanfilippo.stirpe.model.Individual
import it.csanfilippo.stirpe.model.IndividualXref
import it.csanfilippo.stirpe.model.Pedigree
import it.csanfilippo.stirpe.model.PersonalName
import it.csanfilippo.stirpe.model.Sex

/** The tree read from the records, and the GEDCOM version the header declares. */
internal class MappedTree(val tree: FamilyTree, val gedcomVersion: String?)

/**
 * Turns GEDCOM records into a [FamilyTree]. Everything it skips, repairs or does not keep goes into
 * the [report].
 *
 * Families are the source of truth for relationships (`HUSB`, `WIFE`, `CHIL`). The links that
 * individuals give back (`FAMS`, `FAMC`, and the family of an `ADOP` event) only fill gaps.
 * A child's pedigree comes from `FAMC.PEDI`, or else from a relationship to each parent: the
 * `ADOP` event, or the `_FREL` and `_MREL` tags that some programs write.
 */
internal class GedcomMapper(
    private val records: List<GedcomNode>,
    private val report: ReportBuilder,
) {
    /** A pointer to [xref], given on [line] by a [tag] such as `HUSB` or `FAMS`. */
    private class Pointer(val xref: String, val line: Int, val tag: String)

    /**
     * What the file says about how a child relates to the parents of one family: one [pedigree]
     * for the family (`PEDI`), or a relationship to the husband and to the wife (`ADOP`,
     * `_FREL`, `_MREL`), such as `adopted` or `natural`, in lower case.
     */
    private class Relationship(val line: Int) {
        var pedigree: Pedigree? = null
        var toHusband: String? = null
        var toWife: String? = null

        val givesEachParent: Boolean get() = toHusband != null || toWife != null

        /** Takes from [other] what this one does not say yet. */
        fun fillFrom(other: Relationship) {
            pedigree = pedigree ?: other.pedigree
            toHusband = toHusband ?: other.toHusband
            toWife = toWife ?: other.toWife
        }
    }

    private class ChildLink(val family: String, val line: Int, val relationship: Relationship)

    private class IndividualRecord(
        val individual: Individual,
        val spouseLinks: List<Pointer>,
        val childLinks: List<ChildLink>,
    )

    private class FamilyDraft(val xref: String, val line: Int) {
        val spousePointers = mutableListOf<Pointer>()
        val childPointers = mutableListOf<Pointer>()
        val spouses = mutableListOf<String>()
        val children = mutableListOf<String>()

        /** `HUSB` or `WIFE` for each spouse the family itself lists. */
        val roles = HashMap<String, String>()

        /** The line of each child link, for the report. */
        val childLines = HashMap<String, Int>()
        val relationships = HashMap<String, Relationship>()
        var engagement: Event? = null
        var marriage: Event? = null
        var separation: Event? = null
        var divorce: Event? = null
        var annulment: Event? = null
    }

    private val noteRecords = LinkedHashMap<String, GedcomNode>()
    private val usedNotes = HashSet<String>()
    private val individuals = LinkedHashMap<String, IndividualRecord>()
    private val families = LinkedHashMap<String, FamilyDraft>()
    private var gedcomVersion: String? = null

    fun map(): MappedTree {
        readRecords()
        reconcileLinks()
        breakLoops()
        val tree = buildTree()
        for ((xref, note) in noteRecords) if (xref !in usedNotes) report.notKept("NOTE", note.line)
        return MappedTree(tree, gedcomVersion)
    }

    // Records

    private fun readRecords() {
        if (records.isEmpty()) {
            report.problem(null, "The file contains no GEDCOM records.")
            return
        }
        if (records.first().tag != "HEAD") report.problem(records.first().line, "The file does not start with a HEAD record.")
        if (records.none { it.tag == "TRLR" }) report.problem(null, "The file does not end with a TRLR record, so it may be incomplete.")

        // Notes first, so that individuals can refer to notes further down the file.
        for (record in records) {
            val xref = record.xref
            if (record.tag != "NOTE" || xref == null) continue
            if (xref in noteRecords) {
                report.problem(record.line, "Cross-reference @$xref@ is used again; this record is skipped.")
            } else {
                noteRecords[xref] = record
            }
        }
        val usedXrefs = HashSet<String>()
        for (record in records) {
            when (record.tag) {
                "HEAD" -> readHeader(record)
                "TRLR" -> Unit
                "NOTE" -> if (record.xref == null) report.notKept("NOTE", record.line)
                "INDI", "FAM" -> {
                    val xref = record.xref
                    when {
                        xref == null ->
                            report.problem(record.line, "${record.tag} record without a cross-reference such as @I1@; skipped.")
                        !usedXrefs.add(xref) ->
                            report.problem(record.line, "Cross-reference @$xref@ is used again; this record is skipped.")
                        record.tag == "INDI" -> individuals[xref] = readIndividual(xref, record)
                        else -> families[xref] = readFamily(xref, record)
                    }
                }
                else -> report.notKept(record.tag, record.line)
            }
        }
    }

    private fun readHeader(head: GedcomNode) {
        val vers = head.child("GEDC")?.child("VERS") ?: return
        val version = vers.value?.trim()?.ifEmpty { null } ?: return
        gedcomVersion = version
        if (!version.startsWith("5.5")) {
            report.problem(
                vers.line,
                "The file is GEDCOM $version. Stirpe reads GEDCOM 5.5 and 5.5.1, so some data may be misread or skipped.",
            )
        }
    }

    private fun readIndividual(xref: String, record: GedcomNode): IndividualRecord {
        var name: PersonalName? = null
        var sex = Sex.Unknown
        var birth: Event? = null
        var death: Event? = null
        val notes = mutableListOf<String>()
        val spouseLinks = mutableListOf<Pointer>()
        val childLinks = mutableListOf<ChildLink>()
        for (node in record.children) {
            when (node.tag) {
                "NAME" -> if (name == null) name = readName(node) else report.notKept("INDI.NAME (other names)", node.line)
                "SEX" -> sex = readSex(node)
                "BIRT" -> birth = firstEvent(birth, node, "INDI.BIRT")
                "DEAT" -> death = firstEvent(death, node, "INDI.DEAT")
                "NOTE" -> readNote(node, "INDI.NOTE")?.let(notes::add)
                "FAMS" -> {
                    pointer(node)?.let { spouseLinks += Pointer(it, node.line, node.tag) }
                    for (part in node.children) report.notKept("INDI.FAMS.${part.tag}", part.line)
                }
                "FAMC" -> {
                    val relationship = readChildRelationship(node)
                    pointer(node)?.let { childLinks += ChildLink(it, node.line, relationship) }
                }
                "ADOP" -> readAdoption(node)?.let(childLinks::add)
                else -> report.notKept("INDI.${node.tag}", node.line)
            }
        }
        val individual = Individual(
            xref = IndividualXref(xref),
            name = name ?: PersonalName(),
            sex = sex,
            birth = birth,
            death = death,
            note = notes.joinToString("\n\n").ifEmpty { null },
        )
        return IndividualRecord(individual, spouseLinks, childLinks)
    }

    private fun readFamily(xref: String, record: GedcomNode): FamilyDraft {
        val draft = FamilyDraft(xref, record.line)
        for (node in record.children) {
            when (node.tag) {
                "HUSB", "WIFE" -> {
                    pointer(node)?.let { draft.spousePointers += Pointer(it, node.line, node.tag) }
                    for (part in node.children) report.notKept("FAM.${node.tag}.${part.tag}", part.line)
                }
                "CHIL" -> {
                    val relationship = readChildRelationship(node)
                    pointer(node)?.let { child ->
                        draft.childPointers += Pointer(child, node.line, node.tag)
                        draft.relationships.getOrPut(child) { Relationship(node.line) }.fillFrom(relationship)
                    }
                }
                "ENGA" -> draft.engagement = firstEvent(draft.engagement, node, "FAM.ENGA")
                "MARR" -> draft.marriage = firstEvent(draft.marriage, node, "FAM.MARR")
                "DIV" -> draft.divorce = firstEvent(draft.divorce, node, "FAM.DIV")
                "ANUL" -> draft.annulment = firstEvent(draft.annulment, node, "FAM.ANUL")
                "EVEN" -> if (isSeparation(node)) {
                    draft.separation = firstEvent(draft.separation, node, "FAM.EVEN", ignoring = setOf("TYPE"))
                } else {
                    report.notKept("FAM.EVEN", node.line)
                }
                "NOTE" -> {
                    notePointer(node)?.let(usedNotes::add)
                    report.notKept("FAM.NOTE", node.line)
                }
                else -> report.notKept("FAM.${node.tag}", node.line)
            }
        }
        return draft
    }

    // Parts of records

    /**
     * Reads `NAME Given /Surname/ Suffix`. The slashes mark the surname; without them, `GIVN` and
     * `SURN` say which part is which. A name written surname first, `/Surname/ Given`, keeps its
     * given name. Whatever the name cannot keep is reported: a suffix, a `GIVN` or `SURN` that
     * differs from the name, and a word order other than given name first.
     */
    private fun readName(node: GedcomNode): PersonalName {
        val value = node.value.orEmpty()
        // In GIVN and SURN, commas separate several names.
        val givenPart = node.child("GIVN")?.value?.replace(',', ' ')?.asName()
        val surnamePart = node.child("SURN")?.value?.replace(',', ' ')?.asName()
        val firstSlash = value.indexOf('/')
        val secondSlash = if (firstSlash < 0) -1 else value.indexOf('/', firstSlash + 1)
        val given: String?
        val surname: String?
        var suffix: String? = null
        var asWritten = true
        if (firstSlash < 0) {
            surname = surnamePart
            val whole = value.asName()
            given = givenPart ?: whole?.let { if (surname == null) it else it.withoutSurname(surname) }
            asWritten = whole == null || whole == PersonalName(given, surname).fullName
        } else {
            surname = (if (secondSlash < 0) value.substring(firstSlash + 1) else value.substring(firstSlash + 1, secondSlash))
                .asName() ?: surnamePart
            val before = value.substring(0, firstSlash).asName()
            val after = if (secondSlash < 0) null else value.substring(secondSlash + 1).asName()
            if (before == null && after != null) {
                given = givenPart ?: after
                asWritten = false
            } else {
                given = before ?: givenPart
                suffix = after
            }
        }
        for (part in node.children) {
            when (part.tag) {
                "GIVN" -> if (part.value?.replace(',', ' ')?.asName() != given) report.notKept("INDI.NAME.GIVN", part.line)
                "SURN" -> if (part.value?.replace(',', ' ')?.asName() != surname) report.notKept("INDI.NAME.SURN", part.line)
                else -> report.notKept("INDI.NAME.${part.tag}", part.line)
            }
        }
        if (suffix != null && node.child("NSFX") == null) report.notKept("INDI.NAME.NSFX", node.line)
        if (!asWritten) report.notKept("INDI.NAME (word order)", node.line)
        return PersonalName(given, surname)
    }

    private fun readSex(node: GedcomNode): Sex {
        for (part in node.children) report.notKept("INDI.SEX.${part.tag}", part.line)
        return when (val value = node.value?.trim()?.uppercase().orEmpty()) {
            "M", "MALE" -> Sex.Male
            "F", "FEMALE" -> Sex.Female
            "U", "" -> Sex.Unknown
            else -> {
                report.problem(node.line, "Sex \"$value\" read as unknown.")
                Sex.Unknown
            }
        }
    }

    /** The relationship that `INDI.FAMC` or `FAM.CHIL` gives: `PEDI` (only under `FAMC`), `_FREL`, `_MREL`. */
    private fun readChildRelationship(link: GedcomNode): Relationship {
        val relationship = Relationship(link.line)
        val path = if (link.tag == "FAMC") "INDI.FAMC" else "FAM.CHIL"
        for (part in link.children) {
            when {
                part.tag == "PEDI" && link.tag == "FAMC" && relationship.pedigree == null ->
                    relationship.pedigree = readPedigree(part)
                part.tag == "_FREL" && relationship.toHusband == null -> relationship.toHusband = part.value.asRelation()
                part.tag == "_MREL" && relationship.toWife == null -> relationship.toWife = part.value.asRelation()
                else -> report.notKept("$path.${part.tag}", part.line)
            }
        }
        return relationship
    }

    private fun readPedigree(pedi: GedcomNode): Pedigree? =
        when (val value = pedi.value?.trim()?.lowercase().orEmpty()) {
            "" -> null
            else -> pedigreeNamed(value) ?: run {
                report.problem(pedi.line, "Pedigree \"$value\" is not one Stirpe knows; skipped.")
                null
            }
        }

    /**
     * The family that an `ADOP` event names (`2 FAMC @F1@`), as a link to it with the parents who
     * adopted (`3 ADOP HUSB`, `WIFE` or `BOTH`). The event's date and place are not kept.
     */
    private fun readAdoption(adop: GedcomNode): ChildLink? {
        val famc = adop.child("FAMC")
        if (famc == null) {
            report.notKept("INDI.ADOP", adop.line)
            return null
        }
        for (part in adop.children) if (part !== famc) report.notKept("INDI.ADOP.${part.tag}", part.line)
        val family = pointer(famc) ?: return null
        var byWhom: GedcomNode? = null
        for (part in famc.children) {
            if (part.tag == "ADOP" && byWhom == null) byWhom = part else report.notKept("INDI.ADOP.FAMC.${part.tag}", part.line)
        }
        val relationship = Relationship(famc.line)
        when (val parents = byWhom?.value?.trim()?.uppercase().orEmpty()) {
            "HUSB" -> relationship.toHusband = ADOPTED
            "WIFE" -> relationship.toWife = ADOPTED
            else -> {
                if (parents != "" && parents != "BOTH") {
                    report.problem(byWhom!!.line, "Adoption by \"$parents\" read as adoption by both parents.")
                }
                relationship.toHusband = ADOPTED
                relationship.toWife = ADOPTED
            }
        }
        return ChildLink(family, famc.line, relationship)
    }

    /**
     * The event of [node], unless [current] already holds one: only the first of a kind is kept.
     * GEDCOM gives `Y` to say that an event happened; some programs write `N` to say that it did
     * not, so an event marked `N` is skipped.
     */
    private fun firstEvent(current: Event?, node: GedcomNode, path: String, ignoring: Set<String> = emptySet()): Event? {
        val value = node.value?.trim().orEmpty()
        if (value.equals("N", ignoreCase = true)) {
            report.problem(node.line, "${node.tag} N is read as \"did not happen\", so the event is skipped.")
            return current
        }
        if (current != null) {
            report.notKept("$path (repeated)", node.line)
            return current
        }
        if (value.isNotEmpty() && !value.equals("Y", ignoreCase = true)) {
            report.problem(node.line, "Text \"$value\" after ${node.tag} is not kept.")
        }
        var date: GenealogicalDate? = null
        var place: String? = null
        var hasDate = false
        var hasPlace = false
        for (part in node.children) {
            when {
                part.tag in ignoring -> Unit
                part.tag == "DATE" && !hasDate -> {
                    hasDate = true
                    date = readDate(part, path)
                }
                part.tag == "PLAC" && !hasPlace -> {
                    hasPlace = true
                    place = part.value.asText()
                    for (detail in part.children) report.notKept("$path.PLAC.${detail.tag}", detail.line)
                }
                part.tag == "DATE" || part.tag == "PLAC" -> report.notKept("$path.${part.tag} (repeated)", part.line)
                else -> report.notKept("$path.${part.tag}", part.line)
            }
        }
        return Event(date, place)
    }

    private fun readDate(node: GedcomNode, path: String): GenealogicalDate? {
        for (part in node.children) report.notKept("$path.DATE.${part.tag}", part.line)
        val read = GedcomDates.read(node.value.orEmpty()) ?: return null
        read.problem?.let { report.problem(node.line, it) }
        return read.date
    }

    private fun readNote(node: GedcomNode, path: String): String? {
        for (part in node.children) report.notKept("$path.${part.tag}", part.line)
        val xref = notePointer(node) ?: return node.value.asText()
        val record = noteRecords[xref]
        if (record == null) {
            report.problem(node.line, "Note @$xref@ is not in the file; skipped.")
            return null
        }
        if (usedNotes.add(xref)) {
            for (part in record.children) report.notKept("NOTE.${part.tag}", part.line)
        }
        return record.value.asText()
    }

    private fun isSeparation(even: GedcomNode): Boolean =
        even.child("TYPE")?.value?.trim()?.lowercase() in setOf("separation", "separated")

    /** The record [node] points to, such as `F1` for `1 FAMS @F1@`; reports a value that is not a pointer. */
    private fun pointer(node: GedcomNode): String? {
        val xref = node.value?.trim()?.let { POINTER.matchEntire(it)?.groupValues?.get(1) }
        if (xref == null) report.problem(node.line, "${node.tag} should point to a record, such as @F1@; skipped.")
        return xref
    }

    private fun notePointer(node: GedcomNode): String? =
        node.value?.trim()?.let { POINTER.matchEntire(it)?.groupValues?.get(1) }

    // Links

    private fun reconcileLinks() {
        for (family in families.values) {
            for (pointer in family.spousePointers) {
                when {
                    pointer.xref !in individuals -> report.problem(pointer.line, "Family @${family.xref}@ refers to @${pointer.xref}@, which is not an individual in the file; link skipped.")
                    pointer.xref in family.spouses -> report.problem(pointer.line, "Family @${family.xref}@ lists ${who(pointer.xref)} as a spouse twice; the repeat is skipped.")
                    family.spouses.size == 2 -> report.problem(pointer.line, "Family @${family.xref}@ has more than two spouses; ${who(pointer.xref)} is skipped.")
                    else -> {
                        family.spouses += pointer.xref
                        family.roles[pointer.xref] = pointer.tag
                    }
                }
            }
            for (pointer in family.childPointers) {
                when {
                    pointer.xref !in individuals -> report.problem(pointer.line, "Family @${family.xref}@ refers to @${pointer.xref}@, which is not an individual in the file; link skipped.")
                    pointer.xref in family.children -> report.problem(pointer.line, "Family @${family.xref}@ lists ${who(pointer.xref)} as a child twice; the repeat is skipped.")
                    pointer.xref in family.spouses -> report.problem(pointer.line, "Family @${family.xref}@ lists ${who(pointer.xref)} as both spouse and child; the child link is skipped.")
                    else -> {
                        family.children += pointer.xref
                        family.childLines[pointer.xref] = pointer.line
                    }
                }
            }
        }
        for ((xref, record) in individuals) {
            for (link in record.spouseLinks) {
                val family = families[link.xref]
                when {
                    family == null -> report.problem(link.line, "${who(xref)} refers to family @${link.xref}@, which is not in the file; link skipped.")
                    xref in family.spouses -> Unit
                    xref in family.children -> report.problem(link.line, "${who(xref)} is listed as a spouse in family @${link.xref}@, which has them as a child; link skipped.")
                    family.spouses.size == 2 -> report.problem(link.line, "${who(xref)} is listed as a spouse in family @${link.xref}@, which already has two spouses; link skipped.")
                    else -> {
                        family.spouses += xref
                        report.problem(link.line, "${who(xref)} is listed as a spouse in family @${link.xref}@, which did not list them; added.")
                    }
                }
            }
            for (link in record.childLinks) {
                val family = families[link.family]
                when {
                    family == null -> report.problem(link.line, "${who(xref)} refers to family @${link.family}@, which is not in the file; link skipped.")
                    xref in family.spouses -> report.problem(link.line, "${who(xref)} is listed as a child of family @${link.family}@, which has them as a spouse; link skipped.")
                    else -> {
                        if (xref !in family.children) {
                            family.children += xref
                            family.childLines[xref] = link.line
                            report.problem(link.line, "${who(xref)} is listed as a child of family @${link.family}@, which did not list them; added.")
                        }
                        family.relationships.getOrPut(xref) { Relationship(link.line) }.fillFrom(link.relationship)
                    }
                }
            }
        }
    }

    // Loops

    /**
     * Drops the child links that would make someone their own ancestor. Follows each line of
     * descent from the individuals in file order, and drops a link when it leads back to someone
     * earlier on the same line. Every loop loses a link, and no other link is dropped. Takes time
     * in proportion to the size of the file.
     */
    private fun breakLoops() {
        val ids = HashMap<String, Int>(individuals.size * 2)
        individuals.keys.forEachIndexed { id, xref -> ids[xref] = id }

        class Link(val family: FamilyDraft, val child: String, val childId: Int)

        val links = Array(ids.size) { mutableListOf<Link>() }
        for (family in families.values) {
            for (child in family.children) {
                val childId = ids.getValue(child)
                for (spouse in family.spouses) links[ids.getValue(spouse)] += Link(family, child, childId)
            }
        }

        val state = IntArray(ids.size) // NOT_SEEN, ON_LINE (an ancestor on the line being followed) or DONE
        val next = IntArray(ids.size) // the next of each individual's links to follow
        val line = ArrayList<Int>()
        for (start in 0 until ids.size) { // ids follow file order
            if (state[start] != NOT_SEEN) continue
            state[start] = ON_LINE
            line += start
            while (line.isNotEmpty()) {
                val current = line.last()
                if (next[current] == links[current].size) {
                    state[current] = DONE
                    line.removeAt(line.lastIndex)
                    continue
                }
                val link = links[current][next[current]++]
                if (link.child !in link.family.children) continue // dropped through the other spouse
                when (state[link.childId]) {
                    NOT_SEEN -> {
                        state[link.childId] = ON_LINE
                        line += link.childId
                    }
                    ON_LINE -> {
                        link.family.children -= link.child
                        report.problem(
                            link.family.childLines[link.child] ?: link.family.line,
                            "Family @${link.family.xref}@ would make ${who(link.child)} their own ancestor; that child link is skipped.",
                        )
                    }
                }
            }
        }
    }

    // Tree

    private fun buildTree(): FamilyTree {
        val people = individuals.values.map { it.individual }
        val links = families.values.mapNotNull { draft ->
            if (draft.spouses.isEmpty() && draft.children.isEmpty()) {
                report.problem(draft.line, "Family @${draft.xref}@ has no members; skipped.")
                return@mapNotNull null
            }
            Family(
                xref = FamilyXref(draft.xref),
                spouses = draft.spouses.map(::IndividualXref),
                children = draft.children.map { Child(IndividualXref(it), pedigreeOf(draft, it)) },
                engagement = draft.engagement,
                marriage = draft.marriage,
                separation = draft.separation,
                divorce = draft.divorce,
                annulment = draft.annulment,
            )
        }
        // Every link was checked above, so the tree is valid.
        return FamilyTree.of(people, links)
    }

    /**
     * The pedigree of [child] in [family]: what `PEDI` says, or else the relationship to the
     * parents when it is the same for each of them. A parent the file says nothing about is a
     * birth parent. Otherwise birth, and the report says what could not be kept.
     */
    private fun pedigreeOf(family: FamilyDraft, child: String): Pedigree {
        val relationship = family.relationships[child] ?: return Pedigree.Birth
        val stated = relationship.pedigree
        if (!relationship.givesEachParent) return stated ?: Pedigree.Birth
        val toHusband = relationship.toHusband
        val toWife = relationship.toWife
        val toEachParent = family.spouses.map { spouse ->
            when (family.roles[spouse]) {
                "HUSB" -> toHusband ?: BIRTH
                "WIFE" -> toWife ?: BIRTH
                else -> if (toHusband == toWife) toHusband else null // a spouse the family does not list
            }
        }.ifEmpty { listOfNotNull(toHusband, toWife) }
        val byParents = toEachParent.map { it?.let(::pedigreeNamed) }.distinct().singleOrNull()
        val pedigree = stated ?: byParents ?: Pedigree.Birth
        when {
            byParents == null -> report.problem(
                relationship.line,
                "In family @${family.xref}@, the relationship of ${who(child)} is \"${toHusband ?: BIRTH}\" to the husband " +
                    "and \"${toWife ?: BIRTH}\" to the wife. Stirpe keeps one relationship per family " +
                    "(birth, adopted or foster), so it was read as ${pedigree.word}.",
            )
            stated != null && stated != byParents -> report.problem(
                relationship.line,
                "In family @${family.xref}@, ${who(child)} has pedigree \"${stated.word}\" but the relationship " +
                    "\"${byParents.word}\" to the parents; read as ${stated.word}.",
            )
        }
        return pedigree
    }

    /** An individual as the report names them: "Giovanni Rossi (@I1@)", or "@I1@" without a name. */
    private fun who(xref: String): String {
        val name = individuals[xref]?.individual?.name?.fullName.orEmpty()
        return if (name.isEmpty()) "@$xref@" else "$name (@$xref@)"
    }

    private companion object {
        val POINTER = Regex("""^@([^@\s]+)@$""")

        const val NOT_SEEN = 0
        const val ON_LINE = 1
        const val DONE = 2

        const val BIRTH = "birth"
        const val ADOPTED = "adopted"

        /** The pedigree a relationship such as `adopted` or `natural` names, or `null` for others, such as `step`. */
        fun pedigreeNamed(relationship: String): Pedigree? = when (relationship) {
            "birth", "natural", "biological" -> Pedigree.Birth
            "adopted" -> Pedigree.Adopted
            "foster" -> Pedigree.Foster
            else -> null
        }

        val Pedigree.word: String get() = name.lowercase()

        /** Lower case; `null` if blank. */
        fun String?.asRelation(): String? = this?.trim()?.lowercase()?.ifEmpty { null }

        /** This full name without [surname] at its end or start; `null` if nothing else is left. */
        fun String.withoutSurname(surname: String): String? = when {
            this == surname -> null
            endsWith(" $surname") -> removeSuffix(" $surname")
            startsWith("$surname ") -> removePrefix("$surname ")
            else -> this
        }

        /** Trimmed, with inner runs of whitespace as one space; `null` if blank. */
        fun String.asName(): String? = trim().replace(WHITESPACE, " ").ifEmpty { null }

        /** Trimmed; `null` if blank. */
        fun String?.asText(): String? = this?.trim()?.ifEmpty { null }
    }
}
