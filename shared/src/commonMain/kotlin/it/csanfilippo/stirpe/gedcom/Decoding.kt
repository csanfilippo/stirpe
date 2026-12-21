package it.csanfilippo.stirpe.gedcom

/** The text of a GEDCOM file, and the character set it was read with. */
internal class DecodedText(val text: String, val characterSet: String)

/**
 * Decodes a GEDCOM file. A byte order mark, or the zero bytes of UTF-16, decide first, unless a
 * UTF-8 mark is on a file that is not UTF-8; otherwise the character set the header declares
 * (`1 CHAR …`). When the declaration is missing, unknown or wrong, the text is read as UTF-8 if it
 * is valid UTF-8 and as Windows-1252 otherwise, and the report says so. A file that declares a single-byte character set (ANSEL, ANSI, ASCII) but whose
 * bytes are UTF-8 is read as UTF-8: such a file was most likely saved again as UTF-8 by a program
 * that kept its header, and accented letters in genuine ANSEL or Windows-1252 text are almost never
 * valid UTF-8. The text is returned in Unicode Normalization Form C.
 */
internal fun decodeGedcom(bytes: ByteArray, report: ReportBuilder): DecodedText {
    val decoded = when {
        bytes.startsWith(0xEF, 0xBB, 0xBF) -> validUtf8(bytes, from = 3)?.let { DecodedText(it, "UTF-8") } ?: run {
            // The mark is wrong, so the header decides, as if the mark were not there.
            report.problem(null, "The file starts with a UTF-8 byte order mark but is not valid UTF-8, so the mark was ignored.")
            decodeAsDeclared(bytes.copyOfRange(3, bytes.size), report)
        }
        bytes.startsWith(0xFF, 0xFE) -> DecodedText(utf16(bytes, from = 2, littleEndian = true, report), "UTF-16")
        bytes.startsWith(0xFE, 0xFF) -> DecodedText(utf16(bytes, from = 2, littleEndian = false, report), "UTF-16")
        bytes.startsWith(0x30, 0x00) -> DecodedText(utf16(bytes, from = 0, littleEndian = true, report), "UTF-16")
        bytes.startsWith(0x00, 0x30) -> DecodedText(utf16(bytes, from = 0, littleEndian = false, report), "UTF-16")
        else -> decodeAsDeclared(bytes, report)
    }
    return DecodedText(decoded.text.removePrefix("\uFEFF").toNfc(), decoded.characterSet)
}

private fun decodeAsDeclared(bytes: ByteArray, report: ReportBuilder): DecodedText {
    val declared = declaredCharacterSet(bytes)
    if (declared != null && declared.uppercase() in SINGLE_BYTE_SETS && bytes.any { it < 0 }) {
        val utf8 = validUtf8(bytes, from = 0)
        if (utf8 != null) {
            report.problem(null, "The file declares $declared, but its text is UTF-8; it was read as UTF-8.")
            return DecodedText(utf8, "UTF-8")
        }
    }
    return when (declared?.uppercase()) {
        "UTF-8", "UTF8", "UNICODE" -> utf8OrWindows1252(bytes, report, declared)
        "ANSEL" -> {
            val ansel = decodeAnsel(bytes)
            when (val unknown = ansel.unknownBytes) {
                0 -> Unit
                1 -> report.problem(null, "1 byte is not an ANSEL character; it was replaced by \uFFFD.")
                else -> report.problem(null, "$unknown bytes are not ANSEL characters; they were replaced by \uFFFD.")
            }
            DecodedText(ansel.text, "ANSEL")
        }
        in WINDOWS_1252_NAMES -> DecodedText(windows1252(bytes), "Windows-1252")
        "ASCII" -> if (bytes.all { it >= 0 }) {
            DecodedText(windows1252(bytes), "ASCII")
        } else {
            report.problem(null, "The file declares ASCII but contains other characters; it was read as Windows-1252.")
            DecodedText(windows1252(bytes), "Windows-1252")
        }
        null -> utf8OrWindows1252(bytes, report, declared = null)
        else -> utf8OrWindows1252(bytes, report, declared)
    }
}

/**
 * Reads [bytes] as UTF-8 if they are valid UTF-8, and as Windows-1252 otherwise. Reports anything
 * that differs from what the file [declared].
 */
private fun utf8OrWindows1252(bytes: ByteArray, report: ReportBuilder, declared: String?): DecodedText {
    val utf8 = validUtf8(bytes, from = 0)
    val result = if (utf8 != null) DecodedText(utf8, "UTF-8") else DecodedText(windows1252(bytes), "Windows-1252")
    when {
        declared == null ->
            report.problem(null, "The file does not declare its character set; it was read as ${result.characterSet}.")
        declared.uppercase() in setOf("UTF-8", "UTF8") && utf8 == null ->
            report.problem(null, "The file declares UTF-8 but is not valid UTF-8; it was read as Windows-1252.")
        declared.uppercase() !in setOf("UTF-8", "UTF8", "UNICODE") ->
            report.problem(null, "Character set \"$declared\" is not supported; the file was read as ${result.characterSet}, so some characters may be wrong.")
        declared.uppercase() == "UNICODE" && utf8 == null ->
            report.problem(null, "The file declares UNICODE but is neither UTF-16 nor UTF-8; it was read as Windows-1252.")
    }
    return result
}

/** [bytes] from [from] read as UTF-8, or `null` if they are not valid UTF-8. */
private fun validUtf8(bytes: ByteArray, from: Int): String? = try {
    bytes.decodeToString(from, bytes.size, throwOnInvalidSequence = true)
} catch (_: CharacterCodingException) {
    null
}

private val WINDOWS_1252_NAMES = setOf("ANSI", "WINDOWS", "WINDOWS-1252", "CP1252", "ISO-8859-1", "ISO8859-1", "LATIN1")

/** Declared character sets that use one byte per character. */
private val SINGLE_BYTE_SETS = WINDOWS_1252_NAMES + setOf("ANSEL", "ASCII")

/** The value of `1 CHAR` in the header, read before the rest of the file is decoded. */
internal fun declaredCharacterSet(bytes: ByteArray): String? {
    // The header is ASCII in every character set this function is used for.
    val head = CharArray(minOf(bytes.size, 65_536)) { (bytes[it].toInt() and 0xFF).toChar() }.concatToString()
    var inHeader = false
    for (line in head.lineSequence()) {
        val trimmed = line.trim()
        if (trimmed.startsWith("0")) {
            if (inHeader) return null
            inHeader = trimmed.split(WHITESPACE).getOrNull(1)?.uppercase() == "HEAD"
        } else if (inHeader) {
            val parts = trimmed.split(WHITESPACE, limit = 3)
            if (parts.size == 3 && parts[0] == "1" && parts[1].uppercase() == "CHAR") return parts[2].trim().ifEmpty { null }
        }
    }
    return null
}

private fun utf16(bytes: ByteArray, from: Int, littleEndian: Boolean, report: ReportBuilder): String {
    val length = bytes.size - from
    if (length % 2 != 0) report.problem(null, "The file ends with half a UTF-16 character, which was skipped.")
    return CharArray(length / 2) { index ->
        val first = bytes[from + 2 * index].toInt() and 0xFF
        val second = bytes[from + 2 * index + 1].toInt() and 0xFF
        (if (littleEndian) (second shl 8) or first else (first shl 8) or second).toChar()
    }.concatToString()
}

private fun windows1252(bytes: ByteArray): String =
    CharArray(bytes.size) { index ->
        val byte = bytes[index].toInt() and 0xFF
        if (byte in 0x80..0x9F) WINDOWS_1252_80_TO_9F[byte - 0x80] else byte.toChar()
    }.concatToString()

/** Windows-1252 differs from ISO-8859-1 only in 0x80–0x9F. Unassigned bytes keep their C1 code. */
private val WINDOWS_1252_80_TO_9F = charArrayOf(
    '\u20AC', '\u0081', '\u201A', '\u0192', '\u201E', '\u2026', '\u2020', '\u2021',
    '\u02C6', '\u2030', '\u0160', '\u2039', '\u0152', '\u008D', '\u017D', '\u008F',
    '\u0090', '\u2018', '\u2019', '\u201C', '\u201D', '\u2022', '\u2013', '\u2014',
    '\u02DC', '\u2122', '\u0161', '\u203A', '\u0153', '\u009D', '\u017E', '\u0178',
)

private fun ByteArray.startsWith(vararg prefix: Int): Boolean =
    size >= prefix.size && prefix.indices.all { (this[it].toInt() and 0xFF) == prefix[it] }

internal val WHITESPACE = Regex("\\s+")
