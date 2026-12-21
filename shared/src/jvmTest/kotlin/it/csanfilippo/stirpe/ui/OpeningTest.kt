package it.csanfilippo.stirpe.ui

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OpeningTest {

    private val files = FakeFiles(mapOf("/trees/russo.ged" to FakeFiles.fixture("three-generations.ged")))

    @Test
    fun readsAndLaysOutTheFile() = runBlocking {
        val state = StirpeState()
        state.open("/trees/russo.ged", files)
        val document = state.document!!
        assertEquals("russo.ged", document.fileName)
        assertEquals(10, document.tree.individuals.size)
        assertEquals(10, document.layout.cards.size)
        assertEquals("UTF-8", document.report.characterSet)
        assertNull(state.opening)
        assertNull(state.error)
    }

    @Test
    fun aFileThatCannotBeReadLeavesTheOpenOneInPlace() = runBlocking {
        val state = StirpeState()
        state.open("/trees/russo.ged", files)
        state.search("lucia")

        state.open("C:\\Trees\\gone.ged", files)

        assertEquals("russo.ged", state.document?.fileName)
        assertEquals(1, state.matches.size)
        assertNull(state.opening)
        assertEquals("Stirpe could not open gone.ged. C:\\Trees\\gone.ged (No such file or directory)", state.error)
        state.dismissError()
        assertNull(state.error)
    }

    @Test
    fun namesTheFileOnAnyPlatform() {
        assertEquals("rossi.ged", fileNameOf("C:\\Trees\\rossi.ged"))
        assertEquals("rossi.ged", fileNameOf("/home/anna/trees/rossi.ged"))
        assertEquals("rossi.ged", fileNameOf("rossi.ged"))
    }
}
