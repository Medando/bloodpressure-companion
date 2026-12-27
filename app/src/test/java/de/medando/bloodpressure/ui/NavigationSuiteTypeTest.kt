package de.medando.bloodpressure.ui

import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import org.junit.Assert.assertEquals
import org.junit.Test

class NavigationSuiteTypeTest {

    private fun typeFor(widthDp: Int, heightDp: Int) = navigationSuiteType(
        WindowAdaptiveInfo(WindowSizeClass.BREAKPOINTS_V2.computeWindowSizeClass(widthDp, heightDp), Posture()),
    )

    @Test
    fun `phone in portrait shows the bar`() {
        assertEquals(NavigationSuiteType.NavigationBar, typeFor(widthDp = 360, heightDp = 800))
    }

    @Test
    fun `phone in landscape shows the rail`() {
        assertEquals(NavigationSuiteType.NavigationRail, typeFor(widthDp = 800, heightDp = 360))
    }

    @Test
    fun `rail up to just below a medium height, default from there`() {
        assertEquals(NavigationSuiteType.NavigationRail, typeFor(widthDp = 500, heightDp = 479))
        assertEquals(NavigationSuiteType.NavigationBar, typeFor(widthDp = 500, heightDp = 480))
    }

    @Test
    fun `tablet shows the rail`() {
        assertEquals(NavigationSuiteType.NavigationRail, typeFor(widthDp = 1280, heightDp = 800))
    }
}
