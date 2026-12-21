package it.csanfilippo.stirpe.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** What happened while [document] was read: counts, problems, and data that was not kept. */
@Composable
internal fun LoadReportDialog(document: Document, onDismiss: () -> Unit) {
    val report = document.report
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text("Opened ${document.fileName}") },
        text = {
            // A messy file can have thousands of problems, so only those in view are composed.
            LazyColumn(Modifier.heightIn(max = 440.dp)) {
                item { Text(ReportText.summary(document), style = MaterialTheme.typography.bodyMedium) }
                if (report.problems.isNotEmpty()) {
                    item {
                        Column {
                            Section(ReportText.count(report.problems.size, "problem"))
                            Note("Each was skipped or repaired as described.")
                        }
                    }
                    items(report.problems) { problem -> Item(ReportText.problem(problem.line, problem.message)) }
                }
                if (report.notKept.isNotEmpty()) {
                    item {
                        Column {
                            Section("Not kept")
                            Note("Valid data that Stirpe has no place for, by where it sits in the file.")
                        }
                    }
                    items(report.notKept) { kind -> Item(ReportText.notKept(kind.what, kind.count, kind.firstLine)) }
                }
            }
        },
    )
}

@Composable
private fun Section(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp, bottom = 2.dp))
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Item(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
}

/** The sentences of the load report and the status bar. */
internal object ReportText {

    /** `Read 120 individuals and 45 families. Character set UTF-8, GEDCOM 5.5.1.` */
    fun summary(document: Document): String {
        val version = document.report.gedcomVersion?.let { ", GEDCOM $it" } ?: ", no GEDCOM version declared"
        return "Read ${counts(document)}. Character set ${document.report.characterSet}$version."
    }

    /** `120 individuals and 45 families` */
    fun counts(document: Document): String =
        "${count(document.tree.individuals.size, "individual")} and ${count(document.tree.families.size, "family", "families")}"

    fun count(count: Int, one: String, many: String = "${one}s"): String = "$count ${if (count == 1) one else many}"

    fun problem(line: Int?, message: String): String = if (line == null) message else "Line $line: $message"

    fun notKept(what: String, count: Int, firstLine: Int): String =
        if (count == 1) "$what, at line $firstLine" else "$what, ${count} times, first at line $firstLine"
}
