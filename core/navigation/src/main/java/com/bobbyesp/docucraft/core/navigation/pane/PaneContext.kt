/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.docucraft.core.navigation.pane

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import kotlin.reflect.KClass

/**
 * What a destination is allowed to know about the layout it landed in.
 *
 * A destination cannot see whether anything is beside it, only how wide the window is, and the two
 * stop agreeing the moment it fills a wide window alone. The strategy that placed it knows, so the
 * strategy answers (see [sharingTheWindow]).
 */
@Immutable
class PaneContext
internal constructor(
    /** Whether this destination has the window to itself. */
    val isSolePane: Boolean
) {

    /**
     * Whether the destination has to offer its own way back. When it shares the window, the list
     * beside it is still on screen and reachable. When it fills the window, there is nothing else
     * to touch.
     */
    val providesOwnBackAffordance: Boolean
        get() = isSolePane

    override fun equals(other: Any?): Boolean =
        this === other || (other is PaneContext && isSolePane == other.isSolePane)

    override fun hashCode(): Int = isSolePane.hashCode()

    override fun toString(): String = "PaneContext(isSolePane=$isSolePane)"
}

/** Defaults to filling the window, which is right for the single-pane fallback and previews. */
val LocalPaneContext = staticCompositionLocalOf { PaneContext(isSolePane = true) }

/**
 * Tells the destinations of every scene this strategy produces that they share the window.
 *
 * Correct only for a strategy that claims the stack when it really lays entries side by side, such
 * as `ListDetailSceneStrategy` with `shouldHandleSinglePaneLayout` false. The scene's entry count
 * would mislead, because a list alone on a wide window is one entry in a two-pane scaffold.
 */
fun <T : Any> SceneStrategy<T>.sharingTheWindow(): SceneStrategy<T> =
    SharedWindowSceneStrategy(this)

internal class SharedWindowSceneStrategy<T : Any>(private val delegate: SceneStrategy<T>) :
    SceneStrategy<T> {

    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val scope = this

        return with(delegate) { scope.calculateScene(entries) }
            ?.let { PaneAwareScene(it, SharedPane) }
    }

    private companion object {
        val SharedPane = PaneContext(isSolePane = false)
    }
}

/**
 * A scene's identity is `(its class, its key)`, so every wrapped scene would share one class and
 * `NavDisplay` would stop animating between them. Folding the delegate's class into the key keeps
 * the identities distinct.
 */
internal class PaneAwareScene<T : Any>(
    private val delegate: Scene<T>,
    private val paneContext: PaneContext,
) : Scene<T> by delegate {

    /** What this scene tells the destinations it renders, exposed for tests. */
    internal val paneContextForTest: PaneContext
        get() = paneContext

    override val key: Any = WrappedKey(delegate::class, delegate.key)

    override val content: @Composable () -> Unit = {
        CompositionLocalProvider(LocalPaneContext provides paneContext) { delegate.content() }
    }

    override fun equals(other: Any?): Boolean =
        this === other ||
            (other is PaneAwareScene<*> &&
                delegate == other.delegate &&
                paneContext == other.paneContext)

    override fun hashCode(): Int = delegate.hashCode() * 31 + paneContext.hashCode()

    override fun toString(): String = "PaneAwareScene(paneContext=$paneContext, scene=$delegate)"

    internal data class WrappedKey(val sceneClass: KClass<*>, val sceneKey: Any)
}
