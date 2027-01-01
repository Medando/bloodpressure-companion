package de.medando.bloodpressure.ui.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import de.medando.bloodpressure.ui.navigation.TopLevelDestination.ANALYSIS
import de.medando.bloodpressure.ui.navigation.TopLevelDestination.READINGS
import de.medando.bloodpressure.ui.navigation.TopLevelDestination.SETTINGS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationStateTest {

    private data object DetailRoute : NavKey

    private val state = NavigationState(
        selected = mutableStateOf(READINGS),
        backStacks = TopLevelDestination.entries.associateWith { NavBackStack(it.route) },
    )

    @Test
    fun `starts on the first tab at its root`() {
        assertEquals(READINGS, state.topLevel)
        assertTrue(state.isAtTopLevel)
        assertEquals(listOf(READINGS), state.stacksInUse)
    }

    @Test
    fun `another tab is shown on top of the start tab`() {
        state.select(SETTINGS)

        assertEquals(SETTINGS, state.topLevel)
        assertEquals(listOf(READINGS, SETTINGS), state.stacksInUse)
    }

    @Test
    fun `back from a tab root returns to the start tab`() {
        state.select(ANALYSIS)
        state.back()

        assertEquals(READINGS, state.topLevel)
    }

    @Test
    fun `back from a detail screen stays on the tab`() {
        state.select(ANALYSIS)
        state.navigate(DetailRoute)
        assertFalse(state.isAtTopLevel)

        state.back()

        assertEquals(ANALYSIS, state.topLevel)
        assertTrue(state.isAtTopLevel)
    }

    @Test
    fun `navigating to the current screen again does not stack it twice`() {
        state.navigate(DetailRoute)
        state.navigate(DetailRoute)

        assertEquals(listOf(ReadingsRoute, DetailRoute), state.backStacks.getValue(READINGS).toList())
    }

    @Test
    fun `leaving a screen twice only goes back once`() {
        state.select(ANALYSIS)
        state.navigate(DetailRoute)

        state.back(from = DetailRoute)
        state.back(from = DetailRoute)

        assertEquals(ANALYSIS, state.topLevel)
        assertTrue(state.isAtTopLevel)
    }

    @Test
    fun `a tab keeps its stack while another is selected`() {
        state.navigate(DetailRoute)
        state.select(SETTINGS)
        assertTrue(state.isAtTopLevel)

        state.select(READINGS)

        assertFalse(state.isAtTopLevel)
        assertEquals(listOf(ReadingsRoute, DetailRoute), state.backStacks.getValue(READINGS).toList())
    }

    @Test
    fun `selecting the current tab again returns to its root`() {
        state.navigate(DetailRoute)
        state.select(READINGS)

        assertTrue(state.isAtTopLevel)
    }

    private val readingsStack get() = state.backStacks.getValue(READINGS).toList()

    @Test
    fun `a new reading opens on top of the list and keeps the other tab's stack`() {
        state.select(SETTINGS)
        state.navigate(DetailRoute)

        state.openNewReading(keepOpenEditor = false)

        assertEquals(READINGS, state.topLevel)
        assertEquals(listOf(ReadingsRoute, ReadingEditorRoute()), readingsStack)
        assertEquals(listOf(SettingsRoute, DetailRoute), state.backStacks.getValue(SETTINGS).toList())

        state.back()

        assertEquals(READINGS, state.topLevel)
        assertTrue(state.isAtTopLevel)
    }

    @Test
    fun `a new reading replaces an open detail screen`() {
        state.navigate(ReadingDetailRoute(1))

        // As reported by an editor that is closed by now.
        state.openNewReading(keepOpenEditor = true)

        assertEquals(listOf(ReadingsRoute, ReadingEditorRoute()), readingsStack)
    }

    @Test
    fun `a new reading returns to an open editor with input`() {
        state.navigate(ReadingEditorRoute())
        state.navigate(DevicesRoute)
        state.select(ANALYSIS)

        state.openNewReading(keepOpenEditor = true)

        assertEquals(READINGS, state.topLevel)
        assertEquals(listOf(ReadingsRoute, ReadingEditorRoute()), readingsStack)
    }

    @Test
    fun `a new reading returns to an edited reading with input`() {
        state.navigate(ReadingDetailRoute(1))
        state.navigate(ReadingEditorRoute(1))

        state.openNewReading(keepOpenEditor = true)

        assertEquals(listOf(ReadingsRoute, ReadingDetailRoute(1), ReadingEditorRoute(1)), readingsStack)
    }

    @Test
    fun `a new reading replaces an untouched editor by one with another key`() {
        state.navigate(ReadingEditorRoute())
        state.navigate(DevicesRoute)

        state.openNewReading(keepOpenEditor = false)
        assertEquals(listOf(ReadingsRoute, ReadingEditorRoute(instance = 1)), readingsStack)

        state.openNewReading(keepOpenEditor = false)
        assertEquals(listOf(ReadingsRoute, ReadingEditorRoute(instance = 2)), readingsStack)
    }

    @Test
    fun `a new reading replaces an unchanged edit`() {
        state.navigate(ReadingDetailRoute(1))
        state.navigate(ReadingEditorRoute(1))

        state.openNewReading(keepOpenEditor = false)

        assertEquals(READINGS, state.topLevel)
        assertEquals(2, readingsStack.size)
        assertEquals(null, (readingsStack.last() as ReadingEditorRoute).id)
    }
}
