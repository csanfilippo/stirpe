package it.csanfilippo.stirpe.ui

import it.csanfilippo.stirpe.gedcom.GedcomReader
import it.csanfilippo.stirpe.gedcom.LoadReport
import it.csanfilippo.stirpe.layout.ChartLayout
import it.csanfilippo.stirpe.model.FamilyTree

/** An open GEDCOM file: the tree read from it, what happened while reading it, and its chart. */
class Document(
    val fileName: String,
    val tree: FamilyTree,
    val report: LoadReport,
    val layout: ChartLayout = ChartLayout.of(tree),
) {
    val names = NameIndex(tree, layout)

    /** Whether the load report has anything to say beyond the counts. */
    val hasReportDetails: Boolean
        get() = report.problems.isNotEmpty() || report.notKept.isNotEmpty()

    companion object {
        /** Reads and lays out the file [fileName]. It takes a while for a large file, so call it off the main thread. */
        fun read(fileName: String, bytes: ByteArray): Document {
            val result = GedcomReader.read(bytes)
            return Document(fileName, result.tree, result.report)
        }
    }
}

/** Where GEDCOM files come from: the platform's file dialog and file system. */
interface GedcomFiles {
    /** Asks the user which file to open: its path, or `null` if they cancel. */
    suspend fun choose(): String?

    /** The contents of the file at [path]. */
    suspend fun read(path: String): ByteArray
}

/** The name of the file at [path], on any platform: `C:\Trees\rossi.ged` → `rossi.ged`. */
fun fileNameOf(path: String): String = path.substringAfterLast('/').substringAfterLast('\\')
