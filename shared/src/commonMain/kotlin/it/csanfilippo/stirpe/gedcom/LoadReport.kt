package it.csanfilippo.stirpe.gedcom

import it.csanfilippo.stirpe.model.FamilyTree

/** A family tree read from a GEDCOM file, and what happened while reading it. */
data class GedcomReadResult(
    val tree: FamilyTree,
    val report: LoadReport,
)

/**
 * What happened while reading a GEDCOM file.
 *
 * @property characterSet the character set the file was read with, such as `UTF-8` or `ANSEL`.
 * @property gedcomVersion the GEDCOM version the file declares, such as `5.5.1`, if it declares one.
 * @property problems what was wrong in the file and how it was handled, in file order; problems
 *   about the whole file come first.
 * @property notKept valid data that Stirpe does not keep, by kind, in order of first occurrence.
 *   It is not written back when the tree is saved.
 */
data class LoadReport(
    val characterSet: String,
    val gedcomVersion: String?,
    val problems: List<LoadProblem>,
    val notKept: List<NotKept>,
)

/** Something wrong in the file, and how it was handled. [line] is 1-based, or `null` for the whole file. */
data class LoadProblem(
    val line: Int?,
    val message: String,
)

/**
 * A kind of data that Stirpe does not keep, such as burials or sources.
 *
 * @property what where the data sits in the file, as a path of GEDCOM tags such as `INDI.BURI`.
 * @property count how many times it occurs.
 * @property firstLine the line of its first occurrence.
 */
data class NotKept(
    val what: String,
    val count: Int,
    val firstLine: Int,
)

/** Collects a [LoadReport] while a file is read. */
internal class ReportBuilder {
    private class Tally(val firstLine: Int) {
        var count = 0
    }

    private val problems = mutableListOf<LoadProblem>()
    private val notKept = LinkedHashMap<String, Tally>()

    fun problem(line: Int?, message: String) {
        problems += LoadProblem(line, message)
    }

    fun notKept(what: String, line: Int) {
        notKept.getOrPut(what) { Tally(line) }.count++
    }

    fun build(characterSet: String, gedcomVersion: String?): LoadReport = LoadReport(
        characterSet = characterSet,
        gedcomVersion = gedcomVersion,
        problems = problems.sortedBy { it.line ?: 0 },
        notKept = notKept.map { (what, tally) -> NotKept(what, tally.count, tally.firstLine) }.sortedBy { it.firstLine },
    )
}
