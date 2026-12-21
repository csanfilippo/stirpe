package it.csanfilippo.stirpe.platform

import it.csanfilippo.stirpe.ui.GedcomFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/** GEDCOM files through the platform's own file dialog. [parent] is the window the dialog belongs to. */
class DesktopFiles(private val parent: Frame?) : GedcomFiles {

    /** The folder of the last file chosen, where the dialog opens next. */
    private var folder: String? = null

    override suspend fun choose(): String? {
        val dialog = FileDialog(parent, "Open a GEDCOM file", FileDialog.LOAD).apply {
            // Windows filters by this pattern; other platforms use the filter below.
            if (System.getProperty("os.name").orEmpty().startsWith("Windows")) file = "*.ged"
            setFilenameFilter { _, name -> name.endsWith(".ged", ignoreCase = true) }
            folder?.let { directory = it }
            isVisible = true // Returns once the user has chosen or cancelled.
        }
        val name = dialog.file ?: return null
        folder = dialog.directory
        return File(dialog.directory, name).path
    }

    override suspend fun read(path: String): ByteArray = withContext(Dispatchers.IO) { File(path).readBytes() }
}
