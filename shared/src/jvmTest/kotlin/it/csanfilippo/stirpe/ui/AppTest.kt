package it.csanfilippo.stirpe.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import it.csanfilippo.stirpe.App
import it.csanfilippo.stirpe.layout.gedcomOf
import it.csanfilippo.stirpe.layout.randomTree
import it.csanfilippo.stirpe.model.IndividualXref
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AppTest {

    private val fixture = FakeFiles.fixture("three-generations.ged")

    private fun opened(path: String = "/trees/three-generations.ged", test: DesktopComposeUiTest.(StirpeState) -> Unit) =
        runDesktopComposeUiTest(width = 1280, height = 800) {
            val state = StirpeState()
            setContent { App(state, FakeFiles(mapOf("/trees/three-generations.ged" to fixture)), startupFile = path) }
            waitUntil(timeoutMillis = 10_000) { state.document != null || state.error != null }
            waitForIdle()
            test(state)
        }

    /** Saves a screenshot to the folder in `STIRPE_SCREENSHOT_DIR`, if it is set, to look at by eye. */
    private fun DesktopComposeUiTest.screenshot(name: String) {
        val folder = System.getenv("STIRPE_SCREENSHOT_DIR") ?: return
        ImageIO.write(captureToImage().toAwtImage(), "png", File(folder, "$name.png").apply { parentFile.mkdirs() })
    }

    private fun i(xref: String) = IndividualXref(xref)

    @Test
    fun opensAFileAndShowsWhatWasRead() = opened { state ->
        assertEquals("three-generations.ged – Stirpe", state.windowTitle)
        onNodeWithText("three-generations.ged: 10 individuals and 5 families", substring = true).assertExists()
        // The fixture has data Stirpe does not keep, so the report opens by itself.
        onNodeWithText("Opened three-generations.ged").assertExists()
        onNodeWithText("Not kept").assertExists()
        onNodeWithText("INDI.BURI", substring = true).assertExists()
        screenshot("1-load-report")

        onNodeWithText("Close").performClick()
        waitForIdle()
        onNodeWithText("Opened three-generations.ged").assertDoesNotExist()
        screenshot("2-chart")

        onNodeWithText("Load report").performClick()
        waitForIdle()
        onNodeWithText("Opened three-generations.ged").assertExists()
    }

    @Test
    fun findsByNameAndShowsTheDetailsOfTheMatch() = opened { state ->
        onNodeWithText("Close").performClick()
        onNode(hasSetTextAction()).performTextInput("russo")
        waitForIdle()
        assertEquals(listOf("I1", "I3", "I6", "I7", "I8", "I9"), state.matches.map { it.value })
        onNodeWithText("1 of 6").assertExists()
        assertEquals(i("I1"), state.selected)

        onNode(hasSetTextAction()).performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        onNodeWithText("2 of 6").assertExists()
        assertEquals(i("I3"), state.selected)
        onNodeWithText("Giuseppe Russo").assertExists()
        onNodeWithText("12 March 1901, Agrigento, Sicilia, Italia").assertExists()
        screenshot("3-found")

        // A link in the details panel selects the relative and brings them into view.
        onNodeWithText("Maria Grazia Caruso", substring = true).performClick()
        waitForIdle()
        assertEquals(i("I4"), state.selected)
        val card = state.chart.card(i("I4"))!!
        val chart = onNodeWithTag(CHART_TAG).fetchSemanticsNode().size
        assertEquals(chart.width / 2f, state.viewport.toScreenX(card.centerX), 1f)
        assertEquals(chart.height / 2f, state.viewport.toScreenY(card.centerY), 1f)
        onNodeWithText("Annulled").assertExists()
    }

    @Test
    fun selectsTheCardThatIsClicked() = opened { state ->
        onNodeWithText("Close").performClick()
        val card = assertNotNull(state.document!!.layout.card(i("I7")))
        val viewport = state.viewport
        onNodeWithTag(CHART_TAG).performMouseInput { click(Offset(viewport.toScreenX(card.centerX), viewport.toScreenY(card.centerY))) }
        waitForIdle()
        assertEquals(i("I7"), state.selected)
        onNodeWithText("Lucia Russo").assertExists()

        // A click on empty space clears the selection.
        onNodeWithTag(CHART_TAG).performMouseInput { click(Offset(5f, 5f)) }
        waitForIdle()
        assertNull(state.selected)
    }

    @Test
    fun zoomsWithTheKeysAndPansByDragging() = opened { state ->
        onNodeWithText("Close").performClick()
        val chart = onNodeWithTag(CHART_TAG)
        chart.performMouseInput { click(Offset(5f, 5f)) }
        val fitted = state.viewport
        chart.performKeyInput { pressKey(Key.Minus) }
        waitForIdle()
        assertTrue(state.viewport.scale < fitted.scale)
        chart.performKeyInput { pressKey(Key.Zero) }
        waitForIdle()
        assertEquals(fitted, state.viewport)

        chart.performMouseInput {
            press()
            moveBy(Offset(150f, 80f))
            moveBy(Offset(50f, 20f))
            release()
        }
        waitForIdle()
        assertTrue(state.viewport.offsetX > fitted.offsetX + 100f, "${state.viewport} after ${fitted}")
        assertTrue(state.viewport.offsetY > fitted.offsetY + 40f, "${state.viewport} after ${fitted}")
        assertEquals(fitted.scale, state.viewport.scale)
    }

    @Test
    fun focusesALargeTreeOnOneIndividualAndBack() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val big = gedcomOf(randomTree(individuals = 2_000, seed = 7))
        val state = StirpeState()
        setContent { App(state, FakeFiles(mapOf("/trees/big.ged" to big)), startupFile = "/trees/big.ged") }
        waitUntil(timeoutMillis = 20_000) { state.document != null }
        waitForIdle()
        onNodeWithText("big.ged: 2000 individuals", substring = true).assertExists()
        screenshot("5-big-whole")

        onNode(hasSetTextAction()).performTextInput("given1000 ")
        waitForIdle()
        assertEquals(listOf(i("I1000")), state.matches)
        screenshot("6-big-found")
        onNodeWithText("Focus on selected").performClick()
        waitForIdle()
        assertEquals(i("I1000"), state.focus)
        assertTrue(state.chart.cards.size in 3..200, "${state.chart.cards.size} cards around I1000")
        onNodeWithText("Around Given1000", substring = true).assertExists()
        onNodeWithText("3 generations").assertExists()
        screenshot("7-big-focused")

        onNodeWithText("Whole tree").performClick()
        waitForIdle()
        assertNull(state.focus)
        assertEquals(2_000, state.chart.cards.size)
        assertEquals(i("I1000"), state.selected)
    }

    @Test
    fun listsTheProblemsOfAMessyFile() = runDesktopComposeUiTest(width = 1280, height = 800) {
        val state = StirpeState()
        setContent { App(state, FakeFiles(mapOf("/trees/messy.ged" to FakeFiles.fixture("messy.ged"))), startupFile = "/trees/messy.ged") }
        waitUntil(timeoutMillis = 10_000) { state.document != null }
        waitForIdle()
        val problems = state.document!!.report.problems
        assertTrue(problems.isNotEmpty())
        onNodeWithText(ReportText.count(problems.size, "problem")).assertExists()
        onNodeWithText(ReportText.problem(problems[0].line, problems[0].message)).assertExists()
        onNodeWithText("${ReportText.count(problems.size, "problem")} while reading", substring = true).assertExists()
        screenshot("8-messy-report")
    }

    @Test
    fun saysWhyAFileCouldNotBeOpened() = opened(path = "/trees/missing.ged") { state ->
        assertNull(state.document)
        onNodeWithText("The file could not be opened").assertExists()
        onNodeWithText("Stirpe could not open missing.ged.", substring = true).assertExists()
        screenshot("4-error")
        onNodeWithText("OK").performClick()
        waitForIdle()
        assertNull(state.error)
        onNodeWithText("No family tree open").assertExists()
        assertNotEquals("missing.ged – Stirpe", state.windowTitle)
    }
}
