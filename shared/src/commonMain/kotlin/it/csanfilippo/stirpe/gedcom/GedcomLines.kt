package it.csanfilippo.stirpe.gedcom

/**
 * One GEDCOM line and the lines nested under it. Continuation lines (`CONT`, `CONC`) are not
 * nodes: they are already joined into [value].
 *
 * @property line the 1-based line number in the file.
 * @property xref the cross-reference identifier without its `@` signs, as in `0 @I1@ INDI`.
 * @property tag the tag, in upper case.
 */
internal class GedcomNode(
    val line: Int,
    val xref: String?,
    val tag: String,
    value: String?,
) {
    private var text: StringBuilder? = value?.let(::StringBuilder)

    val children = mutableListOf<GedcomNode>()

    /** The line value, with continuation lines joined; `null` if the line had none. */
    val value: String?
        get() = text?.toString()

    fun child(tag: String): GedcomNode? = children.firstOrNull { it.tag == tag }

    /** Joins a continuation line: `CONT` starts a new line of text, `CONC` continues the same one. */
    fun continueWith(tag: String, more: String) {
        val builder = text ?: StringBuilder().also { text = it }
        if (tag == "CONT") builder.append('\n')
        builder.append(more)
    }

    override fun toString(): String = "$line: $tag${xref?.let { " @$it@" }.orEmpty()} ${value.orEmpty()}"
}

/** `level [@xref@] TAG [value]`, with the value after exactly one space, so that its own spaces are kept. */
private val LINE = Regex("""^\s*(\d{1,9})\s+(?:@([^@\s]+)@\s+)?([A-Za-z0-9_]+)(?:[ \t](.*))?$""")

/**
 * Parses GEDCOM text into its records, the level-0 nodes. Accepts any line ending and leading
 * whitespace. Skips lines that are not GEDCOM, and reads a line that skips levels as one level
 * deeper than the line before; both go into the [report]. `@@` in a value becomes `@`.
 */
internal fun parseGedcomLines(text: String, report: ReportBuilder): List<GedcomNode> {
    val records = mutableListOf<GedcomNode>()
    // open[level] is the node most recently read at that level.
    val open = ArrayList<GedcomNode>()
    var lineNumber = 0
    for (raw in text.lineSequence()) {
        lineNumber++
        if (raw.isBlank()) continue
        val match = LINE.matchEntire(raw)
        if (match == null) {
            report.problem(lineNumber, "Not a GEDCOM line; skipped: \"${raw.trim().take(60)}\"")
            continue
        }
        val (levelText, xrefText, tagText) = match.destructured
        val value = match.groups[4]?.value?.replace("@@", "@")
        var level = levelText.toInt()
        if (level > open.size) {
            if (open.isEmpty()) {
                report.problem(lineNumber, "Line before the first record; skipped.")
                continue
            }
            report.problem(lineNumber, "Level $level skips a level; read as level ${open.size}.")
            level = open.size
        }
        val tag = tagText.uppercase()
        if (level == 0) {
            val record = GedcomNode(lineNumber, xrefText.ifEmpty { null }, tag, value)
            records += record
            open.clear()
            open += record
            continue
        }
        val parent = open[level - 1]
        open.subList(level, open.size).clear()
        if (tag == "CONT" || tag == "CONC") {
            parent.continueWith(tag, value.orEmpty())
        } else {
            val node = GedcomNode(lineNumber, xrefText.ifEmpty { null }, tag, value)
            parent.children += node
            open += node
        }
    }
    return records
}
