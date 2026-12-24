/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.feature.settings.presentation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.bobbyesp.docucraft.core.navigation.BackStackNavigator
import com.bobbyesp.docucraft.core.navigation.keys.AboutSettings
import com.bobbyesp.docucraft.core.navigation.keys.AppearanceSettings
import com.bobbyesp.docucraft.core.navigation.keys.BackupSettings
import com.bobbyesp.docucraft.core.navigation.keys.DocumentViewerSettings
import com.bobbyesp.docucraft.core.navigation.keys.PdfViewer
import com.bobbyesp.docucraft.core.navigation.keys.ScanningSettings
import com.bobbyesp.docucraft.core.navigation.keys.Settings
import org.junit.Assert.assertEquals
import org.junit.Test

// Stands for Home, the root the settings are opened from.
private data object Home : NavKey

class SettingsNavigationTest {

    private fun backStack(vararg keys: NavKey) = NavBackStack(*keys)

    @Test
    fun `leaving settings from the list alone returns to what opened it`() {
        val stack = backStack(Home, Settings)

        BackStackNavigator(stack).leaveSettings()

        assertEquals(listOf(Home), stack.toList())
    }

    // A phone never reaches this case, where the list and its detail are both on screen.
    @Test
    fun `leaving settings with a detail open leaves the whole area, not just the detail`() {
        val stack = backStack(Home, Settings, AppearanceSettings)

        BackStackNavigator(stack).leaveSettings()

        assertEquals(listOf(Home), stack.toList())
    }

    @Test
    fun `leaving settings works from the scanning detail too`() {
        val stack = backStack(Home, Settings, ScanningSettings)

        BackStackNavigator(stack).leaveSettings()

        assertEquals(listOf(Home), stack.toList())
    }

    @Test
    fun `leaving settings works from the document viewer detail too`() {
        val stack = backStack(Home, Settings, DocumentViewerSettings)

        BackStackNavigator(stack).leaveSettings()

        assertEquals(listOf(Home), stack.toList())
    }

    @Test
    fun `leaving settings works from the backup detail too`() {
        val stack = backStack(Home, Settings, BackupSettings)

        BackStackNavigator(stack).leaveSettings()

        assertEquals(listOf(Home), stack.toList())
    }

    @Test
    fun `leaving settings works from the about detail too`() {
        val stack = backStack(Home, Settings, AboutSettings)

        BackStackNavigator(stack).leaveSettings()

        assertEquals(listOf(Home), stack.toList())
    }

    // Settings opens over a document, which must survive.
    @Test
    fun `leaving settings stops at whatever was underneath it`() {
        val stack = backStack(Home, document, Settings, AppearanceSettings)

        BackStackNavigator(stack).leaveSettings()

        assertEquals(listOf(Home, document), stack.toList())
    }

    private companion object {
        val document = PdfViewer(documentUuid = "doc-1")
    }
}
