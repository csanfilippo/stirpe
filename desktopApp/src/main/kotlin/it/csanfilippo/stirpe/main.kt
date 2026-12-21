package it.csanfilippo.stirpe

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import it.csanfilippo.stirpe.platform.DesktopFiles
import it.csanfilippo.stirpe.ui.StirpeState

/** Opens the Stirpe window; a GEDCOM file given as the first argument is opened at once. */
fun main(args: Array<String>) = application {
    val state = remember { StirpeState() }
    Window(
        onCloseRequest = ::exitApplication,
        title = state.windowTitle,
        state = rememberWindowState(width = 1280.dp, height = 800.dp),
    ) {
        App(state, remember { DesktopFiles(window) }, startupFile = args.firstOrNull())
    }
}
