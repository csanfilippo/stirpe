package it.csanfilippo.stirpe.gedcom

/**
 * Decodes ANSEL (ANSI Z39.47, the MARC-8 Latin set), the character set of many older GEDCOM files.
 *
 * Bytes below 0x80 are ASCII. Combining diacritics come *before* the letter they modify, the
 * opposite of Unicode, so they are held until the next letter and emitted after it. Bytes that are
 * not ANSEL become U+FFFD; the result says how many there were.
 */
internal class AnselText(val text: String, val unknownBytes: Int)

internal fun decodeAnsel(bytes: ByteArray, from: Int = 0): AnselText {
    val out = StringBuilder(bytes.size - from)
    val pendingMarks = StringBuilder()
    var unknown = 0
    for (index in from until bytes.size) {
        val byte = bytes[index].toInt() and 0xFF
        val mark = COMBINING[byte]
        if (mark != null) {
            pendingMarks.append(mark)
            continue
        }
        when {
            byte < 0x80 -> out.append(byte.toChar())
            byte in IGNORED -> continue
            else -> out.append(SPACING[byte] ?: '\uFFFD'.also { unknown++ })
        }
        out.append(pendingMarks)
        pendingMarks.clear()
    }
    out.append(pendingMarks)
    return AnselText(out.toString(), unknown)
}

/** Non-sorting markers (NSB, NSE), which have no Unicode equivalent. */
private val IGNORED = setOf(0x88, 0x89)

private val SPACING: Map<Int, Char> = mapOf(
    0x8D to '\u200D', // zero width joiner
    0x8E to '\u200C', // zero width non-joiner
    0xA1 to '\u0141', // Ł
    0xA2 to '\u00D8', // Ø
    0xA3 to '\u0110', // Đ
    0xA4 to '\u00DE', // Þ
    0xA5 to '\u00C6', // Æ
    0xA6 to '\u0152', // Œ
    0xA7 to '\u02B9', // soft sign
    0xA8 to '\u00B7', // middle dot
    0xA9 to '\u266D', // music flat
    0xAA to '\u00AE', // ®
    0xAB to '\u00B1', // ±
    0xAC to '\u01A0', // Ơ
    0xAD to '\u01AF', // Ư
    0xAE to '\u02BC', // alif
    0xB0 to '\u02BB', // ayn
    0xB1 to '\u0142', // ł
    0xB2 to '\u00F8', // ø
    0xB3 to '\u0111', // đ
    0xB4 to '\u00FE', // þ
    0xB5 to '\u00E6', // æ
    0xB6 to '\u0153', // œ
    0xB7 to '\u02BA', // hard sign
    0xB8 to '\u0131', // dotless i
    0xB9 to '\u00A3', // £
    0xBA to '\u00F0', // ð
    0xBC to '\u01A1', // ơ
    0xBD to '\u01B0', // ư
    0xBE to '\u25A1', // empty box (GEDCOM)
    0xBF to '\u25A0', // black box (GEDCOM)
    0xC0 to '\u00B0', // °
    0xC1 to '\u2113', // script l
    0xC2 to '\u2117', // sound recording copyright
    0xC3 to '\u00A9', // ©
    0xC4 to '\u266F', // music sharp
    0xC5 to '\u00BF', // ¿
    0xC6 to '\u00A1', // ¡
    0xC7 to '\u00DF', // ß (MARC-8)
    0xC8 to '\u20AC', // € (MARC-8)
    0xCF to '\u00DF', // ß (GEDCOM)
)

private val COMBINING: Map<Int, Char> = mapOf(
    0xE0 to '\u0309', // hook above
    0xE1 to '\u0300', // grave
    0xE2 to '\u0301', // acute
    0xE3 to '\u0302', // circumflex
    0xE4 to '\u0303', // tilde
    0xE5 to '\u0304', // macron
    0xE6 to '\u0306', // breve
    0xE7 to '\u0307', // dot above
    0xE8 to '\u0308', // diaeresis
    0xE9 to '\u030C', // caron
    0xEA to '\u030A', // ring above
    0xEB to '\uFE20', // ligature, left half
    0xEC to '\uFE21', // ligature, right half
    0xED to '\u0315', // comma above right
    0xEE to '\u030B', // double acute
    0xEF to '\u0310', // candrabindu
    0xF0 to '\u0327', // cedilla
    0xF1 to '\u0328', // ogonek
    0xF2 to '\u0323', // dot below
    0xF3 to '\u0324', // diaeresis below
    0xF4 to '\u0325', // ring below
    0xF5 to '\u0333', // double low line
    0xF6 to '\u0332', // low line
    0xF7 to '\u0326', // comma below
    0xF8 to '\u031C', // left half ring below
    0xF9 to '\u032E', // breve below
    0xFA to '\uFE22', // double tilde, left half
    0xFB to '\uFE23', // double tilde, right half
    0xFE to '\u0313', // comma above
)
