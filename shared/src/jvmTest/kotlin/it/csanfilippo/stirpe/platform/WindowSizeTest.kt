package it.csanfilippo.stirpe.platform

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import java.awt.Dimension
import kotlin.test.Test
import kotlin.test.assertEquals

class WindowSizeTest {

    @Test
    fun opensAtItsPreferredSizeOnALargeScreen() {
        val sizes = WindowSize(DpSize(2560.dp, 1400.dp))
        assertEquals(WindowSize.PREFERRED, sizes.opening)
        assertEquals(WindowSize.MINIMUM, sizes.minimum)
    }

    @Test
    fun fitsALaptopScreenScaledTo150Percent() {
        // 1920 by 1080 pixels at 150%, less the taskbar.
        val sizes = WindowSize(DpSize(1280.dp, 688.dp))
        assertEquals(DpSize(1216.dp, 653.6.dp), sizes.opening)
        assertEquals(Dimension(1000, 600), sizes.minimumDimension)
    }

    @Test
    fun neverAsksForMoreThanTheScreenHas() {
        val sizes = WindowSize(DpSize(900.dp, 500.dp))
        assertEquals(DpSize(900.dp, 500.dp), sizes.minimum)
        assertEquals(DpSize(855.dp, 475.dp), sizes.opening)
    }
}
