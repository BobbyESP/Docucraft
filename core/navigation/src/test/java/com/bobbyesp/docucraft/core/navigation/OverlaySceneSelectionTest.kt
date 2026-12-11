/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.navigation

import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategyScope
import com.bobbyesp.docucraft.core.navigation.overlay.OverlayPreference
import com.bobbyesp.docucraft.core.navigation.overlay.OverlaySceneStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which container an overlay destination gets, and what it leaves standing underneath.
 *
 * The choice is the strategy's, so both window sizes can be asserted on a JVM. The scene types are
 * private, so the tests assert the identity handed to `NavDisplay`, where the same destination
 * rendered two ways must be two scenes and rendered the same way twice must be one.
 */
class OverlaySceneSelectionTest {

    @Test
    fun `an adaptive overlay is rendered differently on a narrow and a wide window`() {
        val narrow = sceneFor(deleteOverlay, windowIsWide = false)
        val wide = sceneFor(deleteOverlay, windowIsWide = true)

        assertNotNull(narrow)
        assertNotNull(wide)
        assertNotEquals(
            "A sheet and a dialog of one destination must not share an identity",
            narrow?.key,
            wide?.key,
        )
    }

    // The actions grid is a list of choices, and a dialog would only make it smaller.
    @Test
    fun `an overlay that always wants a sheet is rendered the same on any window`() {
        val narrow = sceneFor(actionsOverlay, windowIsWide = false)
        val wide = sceneFor(actionsOverlay, windowIsWide = true)

        assertNotNull(narrow)
        assertEquals("Asking for a sheet should not change with the window", narrow?.key, wide?.key)
    }

    @Test
    fun `an overlay renders only itself`() {
        val scene = sceneFor(deleteOverlay, windowIsWide = false)

        assertTrue(scene is OverlayScene)
        assertEquals(
            listOf(deleteOverlay.contentKey),
            scene?.entries?.map { it.contentKey },
        )
    }

    @Test
    fun `whatever is underneath stays on screen below the overlay`() {
        val scene = sceneFor(deleteOverlay, windowIsWide = false)

        assertEquals(
            listOf(plainEntry(Home).contentKey),
            (scene as? OverlayScene)?.overlaidEntries?.map { it.contentKey },
        )
    }

    @Test
    fun `a destination with no overlay metadata is left to the layout strategies`() {
        assertNull(calculateScene(windowIsWide = false, entries = listOf(plainEntry(Home))))
    }

    // Claiming a stack whose only entry is the overlay would leave `overlaidEntries` empty, which
    // is
    // not allowed.
    @Test
    fun `an overlay alone on the stack is declined rather than left with nothing beneath it`() {
        assertNull(calculateScene(windowIsWide = false, entries = listOf(deleteOverlay)))
    }

    @Test
    fun `a short window tells its overlays there is no room to stack`() {
        val tall = sceneFor(actionsOverlay, windowIsWide = false, windowIsShort = false)
        val short = sceneFor(actionsOverlay, windowIsWide = false, windowIsShort = true)

        assertNotNull(short)
        assertNotEquals(
            "An overlay told to stack and one told not to must not share an identity",
            tall?.key,
            short?.key,
        )
    }

    // `NavDisplay` keeps the first overlay scene it sees for a key, so a window that changes shape
    // mid-overlay reaches the content only if the key changed with it.
    @Test
    fun `an unchanged window keeps one identity for the same overlay`() {
        assertEquals(
            sceneFor(actionsOverlay, windowIsWide = false, windowIsShort = true)?.key,
            sceneFor(actionsOverlay, windowIsWide = false, windowIsShort = true)?.key,
        )
    }

    private fun sceneFor(
        overlay: NavEntry<NavKey>,
        windowIsWide: Boolean,
        windowIsShort: Boolean = false,
    ): Scene<NavKey>? =
        calculateScene(windowIsWide, windowIsShort, listOf(plainEntry(Home), overlay))

    private fun calculateScene(
        windowIsWide: Boolean,
        windowIsShort: Boolean = false,
        entries: List<NavEntry<NavKey>>,
    ) =
        with(OverlaySceneStrategy<NavKey>(windowIsWide, windowIsShort)) {
            with(SceneStrategyScope<NavKey>()) { calculateScene(entries) }
        }

    private fun plainEntry(key: NavKey) = NavEntry<NavKey>(key = key) {}

    private companion object {
        val deleteOverlay =
            NavEntry<NavKey>(
                key = DeleteDocument(documentUuid = "doc-1"),
                metadata = OverlaySceneStrategy.overlay(),
            ) {}

        val actionsOverlay =
            NavEntry<NavKey>(
                key = DocumentActions(documentUuid = "doc-1"),
                metadata = OverlaySceneStrategy.overlay(OverlayPreference.AlwaysSheet),
            ) {}
    }
}
