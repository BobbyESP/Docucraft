/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.navigation

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import com.bobbyesp.docucraft.core.navigation.pane.PaneAwareScene
import com.bobbyesp.docucraft.core.navigation.pane.PaneContext
import com.bobbyesp.docucraft.core.navigation.pane.sharingTheWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a scene tells the destinations inside it, and what wrapping a scene must not cost.
 *
 * The answer comes from the strategy, not from counting a scene's entries, because a list alone on
 * a wide window is one entry inside a two-pane scaffold, the second pane holding the list's
 * `detailPlaceholder`. The library scene types that could answer are `internal`, so the question
 * goes to whoever made the layout decision.
 */
class PaneContextSceneStrategyTest {

    @Test
    fun `a strategy that shares the window says so to everything it lays out`() {
        val scene = calculateScene(sharing(FakeScene(key = "pair", entries = listOf(entry(Home)))))

        val paneContext = (scene as PaneAwareScene).paneContextForTest

        assertFalse(paneContext.isSolePane)
        assertFalse(
            "Beside the list there is already a way back on screen",
            paneContext.providesOwnBackAffordance,
        )
    }

    // A sole pane means that no layout strategy claimed the stack, not that a scene has one entry.
    @Test
    fun `one entry in a shared scene is still not a sole pane`() {
        val single = FakeScene(key = "list-only", entries = listOf(entry(Home)))

        assertFalse(
            (calculateScene(sharing(single)) as PaneAwareScene).paneContextForTest.isSolePane
        )
    }

    // `ListDetailSceneStrategy` returns null unless two panes really fit, and that null has to
    // survive the wrapper so the stack falls through to the single-pane fallback.
    @Test
    fun `a strategy that declines still declines once wrapped`() {
        assertNull(calculateScene(sharing(scene = null)))
    }

    @Test
    fun `a destination outside any shared scene fills the window`() {
        val default = PaneContext(isSolePane = true)

        assertTrue(default.isSolePane)
        assertTrue(default.providesOwnBackAffordance)
    }

    // `NavDisplay` identifies a scene by `(its class, its key)`, so two scenes that differ only by
    // type, such as a single pane and a list-detail pair, would stop animating between each other
    // unless the wrapped class survives into the key.
    @Test
    fun `wrapping keeps scenes of different types distinguishable`() {
        val one = PaneAwareScene(FakeScene(key = Unit, entries = listOf(entry(Home))), shared)
        val other =
            PaneAwareScene(OtherFakeScene(key = Unit, entries = listOf(entry(Home))), shared)

        assertNotEquals(
            "Two scene types sharing a key must not collapse into one identity",
            one.key,
            other.key,
        )
    }

    @Test
    fun `wrapping keeps the same scene equal to itself`() {
        val entries = listOf(entry(Home), entry(document))

        assertEquals(
            PaneAwareScene(FakeScene(key = "pair", entries = entries), shared),
            PaneAwareScene(FakeScene(key = "pair", entries = entries), shared),
        )
    }

    private fun calculateScene(strategy: SceneStrategy<NavKey>) =
        with(strategy) {
            with(SceneStrategyScope<NavKey>()) { calculateScene(listOf(entry(Home))) }
        }

    /** A strategy that hands back [scene], wrapped the way the shell wraps the real one. */
    private fun sharing(scene: Scene<NavKey>?): SceneStrategy<NavKey> =
        SceneStrategy<NavKey> { scene }.sharingTheWindow()

    private fun entry(key: NavKey) = NavEntry<NavKey>(key = key) {}

    private data class FakeScene(
        override val key: Any,
        override val entries: List<NavEntry<NavKey>>,
    ) : Scene<NavKey> {
        override val previousEntries: List<NavEntry<NavKey>> = entries.dropLast(1)
        override val content: @Composable () -> Unit = {}
    }

    /** A second scene type, standing in for a single pane against a list-detail pair. */
    private data class OtherFakeScene(
        override val key: Any,
        override val entries: List<NavEntry<NavKey>>,
    ) : Scene<NavKey> {
        override val previousEntries: List<NavEntry<NavKey>> = entries.dropLast(1)
        override val content: @Composable () -> Unit = {}
    }

    private companion object {
        val document = PdfViewer(documentUuid = "doc-1")
        val shared = PaneContext(isSolePane = false)
    }
}
