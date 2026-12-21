package it.csanfilippo.stirpe

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import it.csanfilippo.stirpe.platform.DesktopFiles
import it.csanfilippo.stirpe.platform.WindowSize
import it.csanfilippo.stirpe.ui.StirpeState

/** Opens the Stirpe window; a GEDCOM file given as the first argument is opened at once. */
fun main(args: Array<String>) = application {
    val state = remember { StirpeState() }
    val sizes = remember { WindowSize.ofMainScreen() }
    Window(
        onCloseRequest = ::exitApplication,
        title = state.windowTitle,
        state = rememberWindowState(position = WindowPosition(Alignment.Center), size = sizes.opening),
    ) {
        LaunchedEffect(Unit) { window.minimumSize = sizes.minimumDimension }
        App(state, remember { DesktopFiles(window) }, startupFile = args.firstOrNull())
    }
}
