package it.csanfilippo.stirpe.gedcom

import it.csanfilippo.stirpe.model.FamilyXref
import it.csanfilippo.stirpe.model.IndividualXref

/** Lines of the header that [gedcom] puts before the body: body line n is file line n + 5. */
internal const val HEADER_LINES = 5

/** A UTF-8 GEDCOM 5.5.1 file with [body] between the header and the trailer. */
internal fun gedcom(vararg body: String): ByteArray =
    (listOf("0 HEAD", "1 GEDC", "2 VERS 5.5.1", "2 FORM LINEAGE-LINKED", "1 CHAR UTF-8") + body + "0 TRLR")
        .joinToString("\n")
        .encodeToByteArray()

internal fun read(vararg body: String): GedcomReadResult = GedcomReader.read(gedcom(*body))

internal fun GedcomReadResult.individual(xref: String) = tree.individual(IndividualXref(xref))!!

internal fun GedcomReadResult.family(xref: String) = tree.family(FamilyXref(xref))!!

internal fun GedcomReadResult.problemMessages(): List<String> = report.problems.map { it.message }

internal fun GedcomReadResult.hasProblem(fragment: String): Boolean =
    report.problems.any { fragment in it.message }

internal fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
