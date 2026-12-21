package it.csanfilippo.stirpe.gedcom

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DecodingTest {

    /** A file with one individual whose NAME value is [name], declaring [charset] if not null. */
    private fun fileWithName(charset: String?, name: ByteArray): ByteArray {
        val head = buildString {
            append("0 HEAD\n")
            if (charset != null) append("1 CHAR $charset\n")
            append("0 @I1@ INDI\n1 NAME ")
        }
        return head.encodeToByteArray() + name + "\n0 TRLR\n".encodeToByteArray()
    }

    private fun utf16(text: String, littleEndian: Boolean): ByteArray {
        val out = ByteArray(text.length * 2)
        text.forEachIndexed { index, char ->
            val high = (char.code shr 8).toByte()
            val low = (char.code and 0xFF).toByte()
            out[2 * index] = if (littleEndian) low else high
            out[2 * index + 1] = if (littleEndian) high else low
        }
        return out
    }

    private fun nameAndCharset(bytes: ByteArray): Pair<String?, String> {
        val result = GedcomReader.read(bytes)
        return result.tree.individuals.single().name.given to result.report.characterSet
    }

    @Test
    fun readsDeclaredUtf8() {
        val result = GedcomReader.read(fileWithName("UTF-8", "Nicolò".encodeToByteArray()))

        assertEquals("Nicolò", result.individual("I1").name.given)
        assertEquals("UTF-8", result.report.characterSet)
        assertTrue(result.report.problems.isEmpty())
    }

    @Test
    fun readsUtf8WithAByteOrderMark() {
        val bytes = bytes(0xEF, 0xBB, 0xBF) + fileWithName("UTF-8", "Nicolò".encodeToByteArray())

        assertEquals("Nicolò" to "UTF-8", nameAndCharset(bytes))
    }

    @Test
    fun composesAccentsThatComeAsSeparateMarks() {
        val (name, _) = nameAndCharset(fileWithName("UTF-8", "Nicolo\u0300".encodeToByteArray()))

        assertEquals("Nicol\u00F2", name)
    }

    @Test
    fun readsUtf16InBothByteOrdersWithOrWithoutAByteOrderMark() {
        val text = "0 HEAD\n1 CHAR UNICODE\n0 @I1@ INDI\n1 NAME Nicolò\n0 TRLR\n"

        assertEquals("Nicolò" to "UTF-16", nameAndCharset(bytes(0xFF, 0xFE) + utf16(text, littleEndian = true)))
        assertEquals("Nicolò" to "UTF-16", nameAndCharset(bytes(0xFE, 0xFF) + utf16(text, littleEndian = false)))
        assertEquals("Nicolò" to "UTF-16", nameAndCharset(utf16(text, littleEndian = true)))
    }

    @Test
    fun readsWindows1252() {
        // ò, then € and ’, which differ from ISO-8859-1.
        val name = "Nicol".encodeToByteArray() + bytes(0xF2, 0x20, 0x80, 0x20, 0x92)

        assertEquals("Nicolò € \u2019" to "Windows-1252", nameAndCharset(fileWithName("ANSI", name)))
    }

    @Test
    fun readsAsciiThatIsNotAsciiAsWindows1252() {
        val result = GedcomReader.read(fileWithName("ASCII", "Nicol".encodeToByteArray() + bytes(0xF2)))

        assertEquals("Nicolò", result.individual("I1").name.given)
        assertEquals("Windows-1252", result.report.characterSet)
        assertTrue(result.hasProblem("declares ASCII"))
    }

    @Test
    fun readsInvalidUtf8AsWindows1252() {
        val result = GedcomReader.read(fileWithName("UTF-8", "Nicol".encodeToByteArray() + bytes(0xF2)))

        assertEquals("Nicolò", result.individual("I1").name.given)
        assertEquals("Windows-1252", result.report.characterSet)
        assertTrue(result.hasProblem("not valid UTF-8"))
    }

    @Test
    fun ignoresAUtf8ByteOrderMarkOnAFileThatIsNotUtf8() {
        val mark = bytes(0xEF, 0xBB, 0xBF)
        val ignored = "The file starts with a UTF-8 byte order mark but is not valid UTF-8, so the mark was ignored."

        val windows1252 = GedcomReader.read(mark + fileWithName("ANSI", "Nicol".encodeToByteArray() + bytes(0xF2)))
        assertEquals("Nicolò", windows1252.individual("I1").name.given)
        assertEquals("Windows-1252", windows1252.report.characterSet)
        assertEquals(listOf(ignored), windows1252.problemMessages())

        val ansel = GedcomReader.read(mark + fileWithName("ANSEL", "Nicol".encodeToByteArray() + bytes(0xE1, 0x6F)))
        assertEquals("Nicolò", ansel.individual("I1").name.given)
        assertEquals("ANSEL", ansel.report.characterSet)
        assertEquals(listOf(ignored), ansel.problemMessages())

        val utf8 = GedcomReader.read(mark + fileWithName("UTF-8", "Nicol".encodeToByteArray() + bytes(0xF2)))
        assertEquals("Nicolò", utf8.individual("I1").name.given)
        assertEquals(
            listOf(ignored, "The file declares UTF-8 but is not valid UTF-8; it was read as Windows-1252."),
            utf8.problemMessages(),
        )
    }

    @Test
    fun guessesWhenNoCharacterSetIsDeclaredOrItIsUnknown() {
        val undeclared = GedcomReader.read(fileWithName(null, "Nicolò".encodeToByteArray()))
        val unknown = GedcomReader.read(fileWithName("MACINTOSH", "Nicolo".encodeToByteArray()))

        assertEquals("UTF-8", undeclared.report.characterSet)
        assertTrue(undeclared.hasProblem("does not declare its character set"))
        assertTrue(unknown.hasProblem("\"MACINTOSH\" is not supported"))
    }

    @Test
    fun readsAFileThatDeclaresASingleByteCharacterSetButIsUtf8AsUtf8() {
        for (declared in listOf("ANSEL", "ANSI", "ASCII")) {
            val result = GedcomReader.read(fileWithName(declared, "Nicolò".encodeToByteArray()))

            assertEquals("Nicolò", result.individual("I1").name.given, declared)
            assertEquals("UTF-8", result.report.characterSet, declared)
            assertEquals(
                listOf("The file declares $declared, but its text is UTF-8; it was read as UTF-8."),
                result.problemMessages(),
            )
        }
    }

    @Test
    fun aFileThatDeclaresASingleByteCharacterSetAndHasNoAccentsIsReadAsDeclared() {
        val (name, characterSet) = nameAndCharset(fileWithName("ANSEL", "Nicolo".encodeToByteArray()))

        assertEquals("Nicolo" to "ANSEL", name to characterSet)
    }

    @Test
    fun readsAnselWithItsDiacriticsBeforeTheLetter() {
        fun ansel(vararg values: Int) = GedcomReader.read(fileWithName("ANSEL", bytes(*values))).individual("I1").name.given

        assertEquals("Nicolò", ansel(0x4E, 0x69, 0x63, 0x6F, 0x6C, 0xE1, 0x6F))
        assertEquals("Peña", ansel(0x50, 0x65, 0xE4, 0x6E, 0x61))
        assertEquals("François", ansel(0x46, 0x72, 0x61, 0x6E, 0xF0, 0x63, 0x6F, 0x69, 0x73))
        assertEquals("Łucja", ansel(0xA1, 0x75, 0x63, 0x6A, 0x61))
        assertEquals("Strauß", ansel(0x53, 0x74, 0x72, 0x61, 0x75, 0xCF))
        // Two marks on one letter: dot below and circumflex make the single character ộ.
        assertEquals("Ng\u1ED9", ansel(0x4E, 0x67, 0xF2, 0xE3, 0x6F))
    }

    @Test
    fun replacesBytesThatAreNotAnsel() {
        val result = GedcomReader.read(fileWithName("ANSEL", bytes(0x41, 0xAF, 0x42)))

        assertEquals("A\uFFFDB", result.individual("I1").name.given)
        assertTrue(result.hasProblem("1 byte is not an ANSEL character"))
    }
}
