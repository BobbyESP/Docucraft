/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.navigation

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldDefaults
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.SceneStrategyScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pins how the back stack turns into panes, which has no visible symptom until the app opens on a
 * tablet.
 *
 * `ListDetailSceneStrategy` is exercised directly rather than through `NavDisplay`, because its
 * decision is pure and every window size can then be asserted on a JVM without a device.
 *
 * The strategy reads the pane metadata of the last entry and gives up, falling back to a single
 * pane, when that entry has none. Every destination that should keep a neighbour visible therefore
 * says so itself.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
class ListDetailSceneSelectionTest {

    // The list's own `detailPlaceholder` fills the second pane, which is why Home does not stretch
    // across a tablet with nothing beside it.
    @Test
    fun `list alone still claims a scene on a wide window, filled by its placeholder`() {
        val scene = calculateScene(expanded, listOf(listEntry(Home)))

        assertNotNull("The placeholder should hold the detail pane open", scene)
        assertEquals(
            "Only Home is a real entry; the placeholder is not one",
            1,
            scene?.entries?.size,
        )
    }

    @Test
    fun `list alone falls back to a single pane on a narrow window`() {
        val scene = calculateScene(compact, listOf(listEntry(Home)))

        assertNull("On a phone there is no room for a placeholder pane", scene)
    }

    @Test
    fun `list and detail share one scene on a wide window`() {
        val scene = calculateScene(expanded, listOf(listEntry(Home), detailEntry(pdfViewer)))

        assertNotNull("Home and the open document should share the window", scene)
        assertEquals(2, scene?.entries?.size)
    }

    @Test
    fun `list and detail fall back to a single pane on a narrow window`() {
        val scene = calculateScene(compact, listOf(listEntry(Home), detailEntry(pdfViewer)))

        assertNull("On a phone the strategy must defer to the single-pane one", scene)
    }

    // Only the last entry's metadata counts, on any window size.
    @Test
    fun `a destination without a pane role collapses the scene on a wide window`() {
        val scene =
            calculateScene(
                expanded,
                listOf(listEntry(Home), detailEntry(pdfViewer), plainEntry(Settings)),
            )

        assertNull("Without a pane role, the last destination takes the whole window", scene)
    }

    @Test
    fun `panes belonging to different scene keys do not group together`() {
        val scene =
            calculateScene(
                expanded,
                listOf(
                    listEntry(Home, sceneKey = "documents"),
                    detailEntry(pdfViewer, sceneKey = "settings"),
                ),
            )

        assertEquals(
            "Only the entries sharing the last entry's scene key belong to the scene",
            1,
            scene?.entries?.size,
        )
    }

    // The scene key keeps the settings and documents scaffolds apart, so opening settings beside
    // an open document replaces the documents scene rather than absorbing it.
    @Test
    fun `settings forms its own scene rather than joining the documents one`() {
        val scene =
            calculateScene(
                expanded,
                listOf(
                    listEntry(Home, sceneKey = "documents"),
                    detailEntry(pdfViewer, sceneKey = "documents"),
                    listEntry(Settings, sceneKey = "settings"),
                    detailEntry(AppearanceSettings, sceneKey = "settings"),
                ),
            )

        assertEquals(
            "Only the settings pair belongs to this scene",
            contentKeysOf(Settings, AppearanceSettings),
            scene?.entries?.contentKeys(),
        )
    }

    @Test
    fun `settings alone holds its detail pane open with a placeholder`() {
        val scene =
            calculateScene(
                expanded,
                listOf(listEntry(Home, sceneKey = "documents"), listEntry(Settings, "settings")),
            )

        assertNotNull(scene)
        assertEquals(contentKeysOf(Settings), scene?.entries?.contentKeys())
    }

    // With `PopUntilScaffoldValueChange` the strategy pops until the layout visibly changes, and
    // both panes are already on screen. It must leave something behind, because `NavDisplay`
    // throws on an empty stack.
    @Test
    fun `back from a settings detail leaves a non-empty stack`() {
        val entries =
            listOf(
                listEntry(Home, sceneKey = "documents"),
                listEntry(Settings, sceneKey = "settings"),
                detailEntry(AppearanceSettings, sceneKey = "settings"),
            )

        val previous = calculateScene(expanded, entries)?.previousEntries.orEmpty()

        assertEquals(
            "Back should return to the documents scene, not drain the stack",
            contentKeysOf(Home),
            previous.contentKeys(),
        )
    }

    private fun calculateScene(directive: PaneScaffoldDirective, entries: List<NavEntry<NavKey>>) =
        with(strategy(directive)) { with(SceneStrategyScope<NavKey>()) { calculateScene(entries) } }

    private fun strategy(directive: PaneScaffoldDirective) =
        ListDetailSceneStrategy<NavKey>(
            shouldHandleSinglePaneLayout = false,
            backNavigationBehavior = BackNavigationBehavior.PopUntilScaffoldValueChange,
            directive = directive,
            adaptStrategies = ListDetailPaneScaffoldDefaults.adaptStrategies(),
            paneExpansionDragHandle = null,
            paneExpansionState = null,
        )

    private fun listEntry(key: NavKey, sceneKey: Any = Unit) =
        NavEntry<NavKey>(
            key = key,
            metadata = ListDetailSceneStrategy.listPane(sceneKey = sceneKey) {},
        ) {}

    private fun detailEntry(key: NavKey, sceneKey: Any = Unit) =
        NavEntry<NavKey>(key = key, metadata = ListDetailSceneStrategy.detailPane(sceneKey)) {}

    private fun plainEntry(key: NavKey) = NavEntry<NavKey>(key = key) {}

    // `NavEntry.key` is private, so entries are identified by `contentKey`.
    private fun List<NavEntry<NavKey>>.contentKeys() = map { it.contentKey }

    // Asks an entry for its content key rather than spelling it out, because what a content key is
    // made of is the library's business.
    private fun contentKeysOf(vararg keys: NavKey) = keys.map { plainEntry(it).contentKey }

    private companion object {
        val pdfViewer = PdfViewer(documentUuid = "doc-1")

        /** One partition across, as on a phone or a tablet held in portrait. */
        val compact = directive(maxHorizontalPartitions = 1)

        /** Two partitions across, as on a tablet in landscape or an unfolded foldable. */
        val expanded = directive(maxHorizontalPartitions = 2)

        fun directive(maxHorizontalPartitions: Int) =
            PaneScaffoldDirective(
                maxHorizontalPartitions = maxHorizontalPartitions,
                horizontalPartitionSpacerSize = 0.dp,
                maxVerticalPartitions = 1,
                verticalPartitionSpacerSize = 0.dp,
                defaultPanePreferredWidth = 360.dp,
                excludedBounds = emptyList(),
            )
    }
}
