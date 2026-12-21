package it.csanfilippo.stirpe.ui

import java.io.FileNotFoundException

/** Files from memory, for tests; [chosen] is what the file dialog answers. */
class FakeFiles(private val contents: Map<String, ByteArray>, private val chosen: String? = null) : GedcomFiles {
    override suspend fun choose(): String? = chosen

    override suspend fun read(path: String): ByteArray =
        contents[path] ?: throw FileNotFoundException("$path (No such file or directory)")

    companion object {
        /** A GEDCOM fixture file from the test resources. */
        fun fixture(name: String): ByteArray = FakeFiles::class.java.getResourceAsStream("/gedcom/$name")!!.readBytes()
    }
}
