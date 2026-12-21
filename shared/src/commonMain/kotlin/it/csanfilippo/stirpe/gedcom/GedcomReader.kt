package it.csanfilippo.stirpe.gedcom

/**
 * Reads GEDCOM 5.5 and 5.5.1 files into a [it.csanfilippo.stirpe.model.FamilyTree].
 *
 * Reading never fails: whatever is wrong in the file is skipped or repaired, and the
 * [LoadReport] says what and where. Data that the family-tree model has no place for is listed
 * in [LoadReport.notKept].
 */
object GedcomReader {

    fun read(bytes: ByteArray): GedcomReadResult {
        val report = ReportBuilder()
        val decoded = decodeGedcom(bytes, report)
        val records = parseGedcomLines(decoded.text, report)
        val mapped = GedcomMapper(records, report).map()
        return GedcomReadResult(mapped.tree, report.build(decoded.characterSet, mapped.gedcomVersion))
    }
}
