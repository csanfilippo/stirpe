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
 * individuals give back (`FAMS`, `FAMC`) only fill gaps, and give each child's pedigree.
 */
internal class GedcomMapper(
    private val records: List<GedcomNode>,
    private val report: ReportBuilder,
) {
    private class Pointer(val xref: String, val line: Int)

    private class ChildLink(val family: String, val line: Int, val pedigree: Pedigree)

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
        val pedigrees = HashMap<String, Pedigree>()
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
            if (record.tag == "NOTE" && record.xref != null && record.xref !in noteRecords) noteRecords[record.xref] = record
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
                    pointer(node)?.let { spouseLinks += Pointer(it, node.line) }
                    for (part in node.children) report.notKept("INDI.FAMS.${part.tag}", part.line)
                }
                "FAMC" -> pointer(node)?.let { childLinks += ChildLink(it, node.line, readPedigree(node)) }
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
                "HUSB", "WIFE", "CHIL" -> {
                    val pointers = if (node.tag == "CHIL") draft.childPointers else draft.spousePointers
                    pointer(node)?.let { pointers += Pointer(it, node.line) }
                    for (part in node.children) report.notKept("FAM.${node.tag}.${part.tag}", part.line)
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

    private fun readName(node: GedcomNode): PersonalName {
        val value = node.value.orEmpty()
        val firstSlash = value.indexOf('/')
        val secondSlash = if (firstSlash < 0) -1 else value.indexOf('/', firstSlash + 1)
        var given = (if (firstSlash < 0) value else value.substring(0, firstSlash)).asName()
        var surname = when {
            firstSlash < 0 -> null
            secondSlash < 0 -> value.substring(firstSlash + 1)
            else -> value.substring(firstSlash + 1, secondSlash)
        }?.asName()
        val suffix = if (secondSlash < 0) null else value.substring(secondSlash + 1).asName()
        for (part in node.children) {
            when (part.tag) {
                // In GIVN and SURN, commas separate several names.
                "GIVN" -> if (given == null) given = part.value?.replace(',', ' ')?.asName()
                "SURN" -> if (surname == null) surname = part.value?.replace(',', ' ')?.asName()
                else -> report.notKept("INDI.NAME.${part.tag}", part.line)
            }
        }
        if (suffix != null && node.child("NSFX") == null) report.notKept("INDI.NAME.NSFX", node.line)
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

    private fun readPedigree(famc: GedcomNode): Pedigree {
        var pedigree = Pedigree.Birth
        for (part in famc.children) {
            if (part.tag != "PEDI") {
                report.notKept("INDI.FAMC.${part.tag}", part.line)
                continue
            }
            pedigree = when (val value = part.value?.trim()?.lowercase().orEmpty()) {
                "", "birth" -> Pedigree.Birth
                "adopted" -> Pedigree.Adopted
                "foster" -> Pedigree.Foster
                else -> {
                    report.problem(part.line, "Pedigree \"$value\" read as birth.")
                    Pedigree.Birth
                }
            }
        }
        return pedigree
    }

    /** The event of [node], unless [current] already holds one: only the first of a kind is kept. */
    private fun firstEvent(current: Event?, node: GedcomNode, path: String, ignoring: Set<String> = emptySet()): Event {
        if (current != null) {
            report.notKept("$path (repeated)", node.line)
            return current
        }
        val value = node.value?.trim().orEmpty()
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
                    else -> family.spouses += pointer.xref
                }
            }
            for (pointer in family.childPointers) {
                when {
                    pointer.xref !in individuals -> report.problem(pointer.line, "Family @${family.xref}@ refers to @${pointer.xref}@, which is not an individual in the file; link skipped.")
                    pointer.xref in family.children -> report.problem(pointer.line, "Family @${family.xref}@ lists ${who(pointer.xref)} as a child twice; the repeat is skipped.")
                    pointer.xref in family.spouses -> report.problem(pointer.line, "Family @${family.xref}@ lists ${who(pointer.xref)} as both spouse and child; the child link is skipped.")
                    else -> family.children += pointer.xref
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
                            report.problem(link.line, "${who(xref)} is listed as a child of family @${link.family}@, which did not list them; added.")
                        }
                        family.pedigrees[xref] = link.pedigree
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
                children = draft.children.map { Child(IndividualXref(it), draft.pedigrees[it] ?: Pedigree.Birth) },
                engagement = draft.engagement,
                marriage = draft.marriage,
                separation = draft.separation,
                divorce = draft.divorce,
                annulment = draft.annulment,
            )
        }
        return try {
            FamilyTree.of(people, links)
        } catch (_: IllegalArgumentException) {
            // Everything else was checked above, so a line of descent loops back on itself.
            treeWithoutLoops(people, links)
        }
    }

    /**
     * Adds the families one at a time, skipping each child link that would make someone their own
     * ancestor. Slower than [FamilyTree.of], so only used for files that need it.
     */
    private fun treeWithoutLoops(people: List<Individual>, links: List<Family>): FamilyTree {
        var tree = FamilyTree.of(people, emptyList())
        for (family in links) {
            val looping = family.children.filter { child ->
                val descendants = tree.descendants(child.individual)
                family.spouses.any { it in descendants }
            }
            for (child in looping) {
                report.problem(
                    families.getValue(family.xref.value).line,
                    "Family @${family.xref}@ would make ${who(child.individual.value)} their own ancestor; that child link is skipped.",
                )
            }
            tree = tree.addFamily(family.copy(children = family.children - looping.toSet()))
        }
        return tree
    }

    /** An individual as the report names them: "Giovanni Rossi (@I1@)", or "@I1@" without a name. */
    private fun who(xref: String): String {
        val name = individuals[xref]?.individual?.name?.fullName.orEmpty()
        return if (name.isEmpty()) "@$xref@" else "$name (@$xref@)"
    }

    private companion object {
        val POINTER = Regex("""^@([^@\s]+)@$""")

        /** Trimmed, with inner runs of whitespace as one space; `null` if blank. */
        fun String.asName(): String? = trim().replace(WHITESPACE, " ").ifEmpty { null }

        /** Trimmed; `null` if blank. */
        fun String?.asText(): String? = this?.trim()?.ifEmpty { null }
    }
}
