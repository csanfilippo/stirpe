package it.csanfilippo.stirpe.platform

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import java.awt.Dimension
import java.awt.GraphicsEnvironment

/**
 * The sizes of the Stirpe window, given [screen]: the room the screen has for windows, without the
 * taskbar, in density-independent pixels. A laptop at 1920 by 1080 with Windows' usual 150%
 * scaling has about 1280 by 690, so the window cannot simply open at a fixed size.
 */
class WindowSize(private val screen: DpSize) {

    /** The size the window opens at: [PREFERRED], or the most of the screen if that is smaller. */
    val opening: DpSize
        get() = DpSize(minOf(PREFERRED.width, screen.width * FILL), minOf(PREFERRED.height, screen.height * FILL))

    /** The smallest the window may be made, at which the toolbar still fits: [MINIMUM], or the screen if smaller. */
    val minimum: DpSize
        get() = DpSize(minOf(MINIMUM.width, screen.width), minOf(MINIMUM.height, screen.height))

    /** [minimum] for AWT, whose units on a scaled screen are density-independent pixels too. */
    val minimumDimension: Dimension
        get() = Dimension(minimum.width.value.toInt(), minimum.height.value.toInt())

    companion object {
        val PREFERRED = DpSize(1280.dp, 800.dp)
        val MINIMUM = DpSize(1000.dp, 600.dp)

        /** How much of a screen smaller than [PREFERRED] the window takes. */
        private const val FILL = 0.95f

        /** The sizes for the main screen. */
        fun ofMainScreen(): WindowSize {
            val bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
            return WindowSize(DpSize(bounds.width.dp, bounds.height.dp))
        }
    }
}
