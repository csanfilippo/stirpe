package it.csanfilippo.stirpe.gedcom

import it.csanfilippo.stirpe.model.Approximation
import it.csanfilippo.stirpe.model.GenealogicalDate
import it.csanfilippo.stirpe.model.PartialDate

/** A date read from a GEDCOM `DATE` value. [problem] says why it was kept as text, if it was. */
internal class ReadDate(val date: GenealogicalDate, val problem: String? = null)

/**
 * Reads GEDCOM 5.5.1 date values: `12 MAR 1901`, `MAR 1901`, `1901`, `ABT`/`CAL`/`EST`, `BEF`,
 * `AFT`, `BET … AND …` and `(phrase)`. Common variants are accepted too: lower case, full English
 * month names, a dot after a keyword, and `ABOUT`, `CIRCA`, `C.`, `BEFORE`, `AFTER`, `BETWEEN`.
 *
 * Whatever else (other calendars, periods with `FROM`/`TO`, `INT`, dual years such as `1699/00`,
 * B.C., impossible dates) is kept verbatim as a [GenealogicalDate.Phrase], with the reason.
 */
internal object GedcomDates {

    fun read(value: String): ReadDate? {
        val text = value.trim().replace(WHITESPACE, " ")
        if (text.isEmpty()) return null
        if (text.startsWith("(") && text.endsWith(")")) {
            val phrase = text.substring(1, text.length - 1).trim()
            return if (phrase.isEmpty()) null else ReadDate(GenealogicalDate.Phrase(phrase))
        }
        var rest = text
        if (rest.startsWith("@#")) {
            val end = rest.indexOf('@', startIndex = 2)
            val calendar = if (end < 0) "" else rest.substring(2, end).uppercase()
            if (calendar != "DGREGORIAN") return keptAsText(text, "it is not in the Gregorian calendar")
            rest = rest.substring(end + 1).trim()
        }
        val tokens = rest.uppercase().split(' ').map { it.removeSuffix(".") }.filter { it.isNotEmpty() }
        val date = try {
            date(tokens)
        } catch (_: IllegalArgumentException) {
            null // an impossible date, such as 31 FEB 1900, or bounds in the wrong order
        }
        return when {
            date != null -> ReadDate(date)
            tokens.firstOrNull() in setOf("FROM", "TO") -> keptAsText(text, "periods (FROM … TO …) are not supported")
            tokens.firstOrNull() == "INT" -> keptAsText(text, "interpreted dates (INT) are not supported")
            else -> keptAsText(text, "it is not a date Stirpe understands")
        }
    }

    private fun keptAsText(text: String, reason: String) =
        ReadDate(GenealogicalDate.Phrase(text), "Date \"$text\" kept as text: $reason.")

    private fun date(tokens: List<String>): GenealogicalDate? {
        val rest = tokens.drop(1)
        return when (tokens.firstOrNull()) {
            null -> null
            "ABT", "ABOUT", "CIRCA", "CA", "C" -> partial(rest)?.let { GenealogicalDate.Approximate(it, Approximation.About) }
            "CAL" -> partial(rest)?.let { GenealogicalDate.Approximate(it, Approximation.Calculated) }
            "EST" -> partial(rest)?.let { GenealogicalDate.Approximate(it, Approximation.Estimated) }
            "BEF", "BEFORE" -> partial(rest)?.let(GenealogicalDate::Before)
            "AFT", "AFTER" -> partial(rest)?.let(GenealogicalDate::After)
            "BET", "BETWEEN" -> {
                val and = rest.indexOf("AND")
                if (and < 0) return null
                val earliest = partial(rest.subList(0, and))
                val latest = partial(rest.subList(and + 1, rest.size))
                if (earliest != null && latest != null) GenealogicalDate.Between(earliest, latest) else null
            }
            else -> partial(tokens)?.let(GenealogicalDate::Simple)
        }
    }

    private fun partial(tokens: List<String>): PartialDate? = when (tokens.size) {
        1 -> number(tokens[0], maxDigits = 4)?.let { PartialDate(it) }
        2 -> {
            val month = MONTHS[tokens[0]]
            val year = number(tokens[1], maxDigits = 4)
            if (month != null && year != null) PartialDate(year, month) else null
        }
        3 -> {
            val day = number(tokens[0], maxDigits = 2)
            val month = MONTHS[tokens[1]]
            val year = number(tokens[2], maxDigits = 4)
            if (day != null && month != null && year != null) PartialDate(year, month, day) else null
        }
        else -> null
    }

    private fun number(token: String, maxDigits: Int): Int? =
        if (token.length in 1..maxDigits && token.all { it in '0'..'9' }) token.toInt() else null

    private val MONTHS: Map<String, Int> = buildMap {
        val short = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
        val long = listOf(
            "JANUARY", "FEBRUARY", "MARCH", "APRIL", "MAY", "JUNE",
            "JULY", "AUGUST", "SEPTEMBER", "OCTOBER", "NOVEMBER", "DECEMBER",
        )
        short.forEachIndexed { index, name -> put(name, index + 1) }
        long.forEachIndexed { index, name -> put(name, index + 1) }
    }
}
